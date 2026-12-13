package com.company.project.module.familytree.support;

import com.company.project.common.exception.BadRequestException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A bounded versioned XLSX format. Formula cells are never evaluated. */
@Component
@RequiredArgsConstructor
public class GenealogyExcelWorkbook {
    public static final int MAX_FILE_BYTES = 2 * 1024 * 1024;
    public static final int MAX_MEMBERS = 500;
    public static final int MAX_EDGES = 2000;
    private static final String[] MEMBERS = {"memberKey", "fullName", "gender", "lifeStatus", "visibility",
            "unknownName", "birthDate", "deathDate", "deathAnniversary", "hometown", "biography", "generationLevel", "names"};
    private static final String[] RELATIONS = {"fromKey", "toKey", "relationshipType", "parentageKind",
            "parentRole", "status", "visibility", "partnershipState", "episode", "validFrom", "validUntil",
            "sourceNote", "description", "assertedGenerations", "historicalRecordReason"};
    private final ObjectMapper json;

    public record MemberRow(int row, String key, ObjectNode profile) {}
    public record RelationRow(int row, String from, String to, ObjectNode facts) {}
    public record Parsed(List<MemberRow> members, List<RelationRow> relations) {}

    public byte[] write(Map<String, ObjectNode> people, List<RelationRow> relations) {
        try (var workbook = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
            Sheet instructions = workbook.createSheet("Instructions");
            String[] notes = {"VIETLINEAGE_XLSX_V1", "Giữ nguyên tên sheet và các cột.",
                    "Members: memberKey là mã riêng trong file; fullName bắt buộc.",
                    "Relationships: fromKey/toKey phải tham chiếu memberKey trong file; cha/mẹ -> con.",
                    "Ngày sinh/mất: YYYY-MM-DD hoặc JSON GenealogyDate; ngày giỗ và ngày âm dùng JSON.",
                    "names: mảng JSON tên khác; các cột enum dùng đúng mã hệ thống.",
                    "Không dùng công thức, liên kết ngoài, macro. Không chứa tài khoản, file bằng chứng hay ảnh.",
                    "Nhập chỉ thêm mới; không ghi đè, không liên kết tài khoản; xem trước trước khi xác nhận.",
                    "Tối đa 500 thành viên, 2000 quan hệ, 2 MiB. Chỉ xuất hồ sơ đang hoạt động trong cây.",
                    "Mẫu và file xuất cùng định dạng; không tự suy diễn quan hệ khi thiếu dữ liệu."};
            for (int i = 0; i < notes.length; i++) instructions.createRow(i).createCell(0).setCellValue(notes[i]);
            instructions.setColumnWidth(0, 100 * 256);
            Sheet members = workbook.createSheet("Members");
            header(members, MEMBERS);
            int n = 1;
            for (var person : people.entrySet()) {
                var row = members.createRow(n++);
                row.createCell(0).setCellValue(person.getKey());
                for (int i = 1; i < MEMBERS.length; i++) textCell(row, i, person.getValue().get(MEMBERS[i]));
            }
            Sheet edges = workbook.createSheet("Relationships");
            header(edges, RELATIONS);
            n = 1;
            for (var relation : relations) {
                var row = edges.createRow(n++);
                row.createCell(0).setCellValue(relation.from());
                row.createCell(1).setCellValue(relation.to());
                for (int i = 2; i < RELATIONS.length; i++) textCell(row, i, relation.facts().get(RELATIONS[i]));
            }
            workbook.write(out);
            byte[] result = out.toByteArray();
            if (result.length > MAX_FILE_BYTES) throw invalid("Workbook exceeds 2 MiB");
            return result;
        } catch (IOException failure) {
            throw new IllegalStateException("Unable to write XLSX", failure);
        }
    }

    private void header(Sheet sheet, String[] columns) {
        Row row = sheet.createRow(0);
        for (int i = 0; i < columns.length; i++) {
            row.createCell(i).setCellValue(columns[i]);
            sheet.setColumnWidth(i, (i == 1 ? 28 : 22) * 256);
        }
        sheet.createFreezePane(0, 1);
    }

    private void textCell(Row row, int index, JsonNode value) {
        if (value != null && !value.isNull()) {
            // setCellValue(String) creates a literal text cell even if the text begins with "=".
            String text = value.isTextual() ? value.textValue() : value.toString();
            if (text.length() > 32767) throw invalid("Cell exceeds XLSX text limit");
            row.createCell(index, CellType.STRING).setCellValue(text);
        }
    }

    public Parsed read(byte[] bytes) {
        if (bytes == null || bytes.length < 4 || bytes.length > MAX_FILE_BYTES
                || bytes[0] != 'P' || bytes[1] != 'K') throw invalid("Only a bounded XLSX file is accepted");
        checkZip(bytes);
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            if (workbook.getNumberOfSheets() != 3 || workbook.getSheet("Instructions") == null
                    || workbook.getSheet("Members") == null || workbook.getSheet("Relationships") == null
                    || !workbook.getExternalLinksTable().isEmpty()) throw invalid("Invalid workbook sheets or external links");
            var instructions = workbook.getSheet("Instructions");
            if (instructions.getLastRowNum() > 30 || instructions.getRow(0) == null
                    || !"VIETLINEAGE_XLSX_V1".equals(cell(instructions.getRow(0), 0))) throw invalid("Unsupported workbook version");
            for (Sheet sheet : workbook) {
                for (Row row : sheet) {
                    if (row.getLastCellNum() > 32) throw invalid("Unexpected columns");
                    for (var c : row) {
                        if (c.getCellType() == CellType.FORMULA || c.getHyperlink() != null) {
                            throw invalid("Formula cells and hyperlinks are not accepted");
                        }
                    }
                }
            }
            Sheet members = workbook.getSheet("Members");
            Sheet relations = workbook.getSheet("Relationships");
            checkHeader(members, MEMBERS, MAX_MEMBERS);
            // The appended optional column keeps existing V1 workbooks readable.
            String[] relationshipColumns = relations.getRow(0) != null
                    && relations.getRow(0).getLastCellNum() == RELATIONS.length - 1
                    ? java.util.Arrays.copyOf(RELATIONS, RELATIONS.length - 1) : RELATIONS;
            checkHeader(relations, relationshipColumns, MAX_EDGES);
            List<MemberRow> people = new ArrayList<>();
            for (int n = 1; n <= members.getLastRowNum(); n++) {
                Row row = members.getRow(n);
                if (empty(row)) continue;
                try {
                    ObjectNode p = json.createObjectNode();
                    for (int i = 1; i < MEMBERS.length; i++) {
                        String value = cell(row, i);
                        if (value == null) continue;
                        String column = MEMBERS[i];
                        switch (column) {
                            case "unknownName" -> {
                                if (!value.equals("true") && !value.equals("false")) throw invalid("Invalid boolean");
                                p.put(column, Boolean.parseBoolean(value));
                            }
                            case "generationLevel" -> p.put(column, Integer.parseInt(value));
                            case "birthDate", "deathDate" -> putDate(p, column, value, true);
                            case "deathAnniversary" -> putDate(p, column, value, false);
                            case "names" -> p.set(column, json.readTree(value));
                            default -> p.put(column, value);
                        }
                    }
                    people.add(new MemberRow(n + 1, key(cell(row, 0)), p));
                } catch (RuntimeException | IOException ex) {
                    throw invalid("Invalid Members row " + (n + 1));
                }
            }
            List<RelationRow> edges = new ArrayList<>();
            for (int n = 1; n <= relations.getLastRowNum(); n++) {
                Row row = relations.getRow(n);
                if (empty(row)) continue;
                try {
                    ObjectNode p = json.createObjectNode();
                    for (int i = 2; i < RELATIONS.length; i++) {
                        String value = cell(row, i);
                        if (value == null) continue;
                        String column = RELATIONS[i];
                        switch (column) {
                            case "assertedGenerations" -> p.put(column, Integer.parseInt(value));
                            case "validFrom", "validUntil" -> putDate(p, column, value, true);
                            default -> p.put(column, value);
                        }
                    }
                    edges.add(new RelationRow(n + 1, key(cell(row, 0)), key(cell(row, 1)), p));
                } catch (RuntimeException | IOException ex) {
                    throw invalid("Invalid Relationships row " + (n + 1));
                }
            }
            if (people.isEmpty()) throw invalid("Members must contain at least one row");
            return new Parsed(List.copyOf(people), List.copyOf(edges));
        } catch (BadRequestException failure) {
            throw failure;
        } catch (RuntimeException | IOException failure) {
            throw invalid("Unreadable XLSX file");
        }
    }

    private void checkZip(byte[] bytes) {
        // Bound decompressed data before letting POI load XML, including shared strings.
        long expanded = 0;
        int count = 0;
        var names = new java.util.HashSet<String>();
        try (var zip = new java.util.zip.ZipInputStream(new ByteArrayInputStream(bytes))) {
            java.util.zip.ZipEntry entry;
            byte[] buffer = new byte[8192];
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                String lower = name.toLowerCase(java.util.Locale.ROOT);
                if (++count > 200 || !names.add(name) || name.startsWith("/") || name.contains("..")
                        || lower.contains("vbaproject") || lower.contains("externallinks")
                        || lower.startsWith("xl/embeddings/")) throw invalid("Unsupported workbook package");
                int read;
                while ((read = zip.read(buffer)) != -1) {
                    expanded += read;
                    if (expanded > 32L * 1024 * 1024) throw invalid("Workbook expands beyond safe limit");
                }
                zip.closeEntry();
            }
            if (count == 0) throw invalid("Invalid workbook package");
        } catch (IOException failure) {
            throw invalid("Invalid workbook package");
        }
    }

    private void putDate(ObjectNode node, String column, String value, boolean allowIso) throws IOException {
        if (allowIso && value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            node.set(column, json.valueToTree(com.company.project.module.familytree.entity.GenealogyDate.exact(java.time.LocalDate.parse(value))));
            return;
        }
        JsonNode date = json.readTree(value);
        if (date == null || !date.isObject()) throw invalid("Date must be a structured object");
        var allowed = java.util.Set.of("calendar", "precision", "qualifier", "year", "month", "day",
                "leapMonth", "rangeStart", "rangeEnd", "rawText");
        date.fieldNames().forEachRemaining(field -> { if (!allowed.contains(field)) throw invalid("Unexpected date field"); });
        node.set(column, date);
    }

    private void checkHeader(Sheet sheet, String[] columns, int maxRows) {
        if (sheet.getLastRowNum() > maxRows || sheet.getRow(0) == null
                || sheet.getRow(0).getLastCellNum() != columns.length) throw invalid("Invalid sheet size or header");
        for (int i = 0; i < columns.length; i++) {
            if (!columns[i].equals(cell(sheet.getRow(0), i))) throw invalid("Unexpected header");
        }
        for (Row row : sheet) if (row.getLastCellNum() > columns.length) throw invalid("Unexpected columns");
    }

    private boolean empty(Row row) {
        if (row == null) return true;
        for (var c : row) if (c.getCellType() != CellType.BLANK
                && !(c.getCellType() == CellType.STRING && c.getStringCellValue().isBlank())) return false;
        return true;
    }

    private String cell(Row row, int i) {
        var c = row.getCell(i);
        if (c == null || c.getCellType() == CellType.BLANK) return null;
        String value = switch (c.getCellType()) {
            case STRING -> c.getStringCellValue();
            case BOOLEAN -> String.valueOf(c.getBooleanCellValue());
            case NUMERIC -> {
                double d = c.getNumericCellValue();
                if (!Double.isFinite(d) || d != Math.rint(d) || Math.abs(d) > 1000000) throw invalid("Use text cells");
                yield Long.toString((long) d);
            }
            default -> throw invalid("Unsupported cell type");
        };
        return value.isBlank() ? null : value;
    }

    private String key(String value) {
        if (value == null || !value.matches("[A-Za-z0-9_-]{1,64}")) throw invalid("Invalid workbook key");
        return value;
    }

    private BadRequestException invalid(String message) { return new BadRequestException(message); }
}
