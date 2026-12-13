package com.company.project.module.familytree.support;

import com.company.project.common.exception.BadRequestException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.util.stream.IntStream;
import org.apache.poi.common.usermodel.HyperlinkType;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GenealogyExcelPackageBoundaryTest {
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private final GenealogyExcelWorkbook workbook = new GenealogyExcelWorkbook(json);

    @ParameterizedTest
    @ValueSource(strings = {"../source.xml", "/source.xml", "xl/vbaProject.bin", "xl/externalLinks/link.xml", "xl/embeddings/object.bin"})
    void unsafeArchivePartsAreRejectedBeforePoiLoadsThem(String name) throws Exception {
        byte[] payload = archive(List.of(name), 0);
        assertThatThrownBy(() -> workbook.read(payload)).isInstanceOf(BadRequestException.class)
                .hasMessage("Unsupported workbook package");
    }

    @Test
    void archiveEntryCountAndExpandedBytesHaveIndependentBudgets() throws Exception {
        var names = IntStream.range(0, 201).mapToObj(i -> "part-" + i).toList();
        byte[] many = archive(names, 0);
        assertThatThrownBy(() -> workbook.read(many)).isInstanceOf(BadRequestException.class)
                .hasMessage("Unsupported workbook package");
        byte[] expanded = archive(List.of("part"), 32 * 1024 * 1024 + 1);
        assertThat(expanded.length).isLessThan(GenealogyExcelWorkbook.MAX_FILE_BYTES);
        assertThatThrownBy(() -> workbook.read(expanded)).isInstanceOf(BadRequestException.class)
                .hasMessage("Workbook expands beyond safe limit");
    }

    @Test
    void duplicateLocalZipNamesCannotShadowAnEarlierPart() throws Exception {
        byte[] raw = archive(List.of("first.xml", "other.xml"), 1);
        byte[] oldName = "other.xml".getBytes(StandardCharsets.US_ASCII);
        byte[] newName = "first.xml".getBytes(StandardCharsets.US_ASCII);
        for (int i = 0; i <= raw.length - oldName.length; i++) {
            boolean match = true;
            for (int j = 0; j < oldName.length; j++) {
                match &= raw[i + j] == oldName[j];
            }
            if (match) {
                System.arraycopy(newName, 0, raw, i, newName.length);
            }
        }
        assertThatThrownBy(() -> workbook.read(raw)).isInstanceOf(BadRequestException.class)
                .hasMessage("Unsupported workbook package");
    }

    @Test
    void absentTruncatedWrongMagicAndEmptyArchivesAreRejected() throws Exception {
        for (byte[] raw : new byte[][]{null, new byte[3], new byte[]{'P', 'x', 3, 4},
                new byte[]{'x', 'K', 3, 4}, new byte[GenealogyExcelWorkbook.MAX_FILE_BYTES + 1]}) {
            assertThatThrownBy(() -> workbook.read(raw)).isInstanceOf(BadRequestException.class)
                    .hasMessage("Only a bounded XLSX file is accepted");
        }
        byte[] empty = archive(List.of(), 0);
        assertThatThrownBy(() -> workbook.read(empty)).isInstanceOf(BadRequestException.class)
                .hasMessage("Invalid workbook package");
    }

    @ParameterizedTest
    @ValueSource(strings = {"extra", "instructions", "members", "relationships", "instruction-limit", "instruction-row", "version", "wide"})
    void onlyTheVersionedThreeSheetContractCanBeRead(String invalid) throws Exception {
        byte[] raw = mutate(xlsx -> {
            switch (invalid) {
                case "extra" -> xlsx.createSheet("Unexpected");
                case "instructions" -> xlsx.setSheetName(0, "Other");
                case "members" -> xlsx.setSheetName(1, "Other");
                case "relationships" -> xlsx.setSheetName(2, "Other");
                case "instruction-limit" -> xlsx.getSheetAt(0).createRow(31).createCell(0).setCellValue("Other");
                case "instruction-row" -> xlsx.getSheetAt(0).removeRow(xlsx.getSheetAt(0).getRow(0));
                case "version" -> xlsx.getSheetAt(0).getRow(0).getCell(0).setCellValue("VIETLINEAGE_XLSX_V2");
                case "wide" -> xlsx.getSheetAt(0).getRow(0).createCell(32).setCellValue("Unexpected");
                default -> throw new IllegalArgumentException(invalid);
            }
        });
        assertThatThrownBy(() -> workbook.read(raw)).isInstanceOf(BadRequestException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "short", "wrong", "wide"})
    void headerShapeAndDataWidthMustMatchTheVersionedColumns(String invalid) throws Exception {
        byte[] raw = mutate(xlsx -> {
            var sheet = xlsx.getSheet("Members");
            var header = sheet.getRow(0);
            switch (invalid) {
                case "missing" -> sheet.removeRow(header);
                case "short" -> header.removeCell(header.getCell(12));
                case "wrong" -> header.getCell(0).setCellValue("id");
                case "wide" -> sheet.getRow(1).createCell(13).setCellValue("Unexpected");
                default -> throw new IllegalArgumentException(invalid);
            }
        });
        assertThatThrownBy(() -> workbook.read(raw)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void linksAndErrorCellsAreRejectedWithoutEvaluation() throws Exception {
        byte[] linked = mutate(xlsx -> {
            var link = xlsx.getCreationHelper().createHyperlink(HyperlinkType.URL);
            link.setAddress("https://synthetic.invalid/private");
            xlsx.getSheet("Members").getRow(1).getCell(1).setHyperlink(link);
        });
        assertThatThrownBy(() -> workbook.read(linked)).isInstanceOf(BadRequestException.class)
                .hasMessage("Formula cells and hyperlinks are not accepted");
        byte[] error = mutate(xlsx -> xlsx.getSheet("Members").getRow(1).getCell(1)
                .setCellErrorValue(FormulaError.VALUE.getCode()));
        assertThatThrownBy(() -> workbook.read(error)).isInstanceOf(BadRequestException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.5", "1000001", "NaN", "Infinity"})
    void numericCellsCannotHideFractionalHugeOrNonfiniteValues(String value) throws Exception {
        byte[] raw = mutate(xlsx -> {
            var cell = xlsx.getSheet("Members").getRow(1).createCell(11, CellType.NUMERIC);
            cell.getCTCell().setV(value);
        });
        assertThatThrownBy(() -> workbook.read(raw)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void typedBooleanAndWholeNumbersRemainTypedAndBlankPhysicalRowsDoNotCreatePeople() throws Exception {
        byte[] raw = mutate(xlsx -> {
            var sheet = xlsx.getSheet("Members");
            var row = sheet.getRow(1);
            row.getCell(0).setCellValue(123);
            row.createCell(5).setCellValue(false);
            row.createCell(11).setCellValue(3);
            sheet.createRow(2).createCell(0, CellType.BLANK);
            sheet.getRow(2).createCell(1).setCellValue(" ");
            sheet.createRow(4).createCell(0, CellType.BLANK);
            xlsx.getSheet("Relationships").createRow(2).createCell(0).setCellValue(" ");
        });
        var result = workbook.read(raw);
        assertThat(result.members()).hasSize(1);
        assertThat(result.members().get(0).row()).isEqualTo(2);
        assertThat(result.members().get(0).key()).isEqualTo("123");
        assertThat(result.members().get(0).profile().path("unknownName").booleanValue()).isFalse();
        assertThat(result.members().get(0).profile().path("generationLevel").intValue()).isEqualTo(3);
        assertThat(result.relations()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "a/b", "overlong"})
    void everyNonemptyMemberRowNeedsABoundedLocalKey(String invalid) throws Exception {
        byte[] raw = mutate(xlsx -> xlsx.getSheet("Members").getRow(1).getCell(0)
                .setCellValue(invalid.equals("overlong") ? "x".repeat(65) : invalid));
        assertThatThrownBy(() -> workbook.read(raw)).isInstanceOf(BadRequestException.class)
                .hasMessage("Invalid Members row 2");
    }

    @ParameterizedTest
    @CsvSource(value = {"6|null", "6|[]", "6|{", "6|{\"unexpected\":1}", "6|2026-02-30", "8|2026-12-13", "5|TRUE", "11|many"}, delimiter = '|')
    void malformedDatesAndTypedFieldsCannotEnterMemberProfiles(int column, String value) throws Exception {
        byte[] raw = mutate(xlsx -> xlsx.getSheet("Members").getRow(1).createCell(column).setCellValue(value));
        assertThatThrownBy(() -> workbook.read(raw)).isInstanceOf(BadRequestException.class)
                .hasMessage("Invalid Members row 2");
    }

    @ParameterizedTest
    @CsvSource(value = {"9|[]", "10|{\"unexpected\":1}", "13|many"}, delimiter = '|')
    void malformedRelationshipFactsCannotBeSilentlyDropped(int column, String value) throws Exception {
        byte[] raw = mutate(xlsx -> {
            var row = xlsx.getSheet("Relationships").createRow(1);
            row.createCell(0).setCellValue("M1");
            row.createCell(1).setCellValue("M2");
            row.createCell(column).setCellValue(value);
        });
        assertThatThrownBy(() -> workbook.read(raw)).isInstanceOf(BadRequestException.class)
                .hasMessage("Invalid Relationships row 2");
    }

    @Test
    void writerBoundsLiteralCellSizeAndTheFinalCompressedPackage() {
        var longCell = json.createObjectNode().put("fullName", "Synthetic").put("biography", "x".repeat(32768));
        assertThatThrownBy(() -> workbook.write(Map.of("M1", longCell), List.of()))
                .isInstanceOf(BadRequestException.class).hasMessage("Cell exceeds XLSX text limit");
        var people = new LinkedHashMap<String, ObjectNode>();
        Random random = new Random(17);
        for (int i = 0; i < 150; i++) {
            byte[] bytes = new byte[18000];
            random.nextBytes(bytes);
            people.put("M" + i, json.createObjectNode().put("fullName", "Synthetic " + i)
                    .put("biography", Base64.getEncoder().encodeToString(bytes)));
        }
        assertThatThrownBy(() -> workbook.write(people, List.of())).isInstanceOf(BadRequestException.class)
                .hasMessage("Workbook exceeds 2 MiB");
    }

    @Test
    void anEmptyTemplateCannotBeImportedAsAnEmptyAppendOperation() {
        byte[] empty = workbook.write(Map.of(), List.of());
        assertThatThrownBy(() -> workbook.read(empty)).isInstanceOf(BadRequestException.class)
                .hasMessage("Members must contain at least one row");
    }

    @Test
    void structuredAndIsoDatesAndRelationshipNumbersRoundTripAsFacts() {
        var date = json.createObjectNode().put("calendar", "SOLAR").put("precision", "DAY")
                .put("qualifier", "EXACT").put("year", 1980).put("month", 1).put("day", 2);
        var profile = json.createObjectNode().put("fullName", "Synthetic").put("unknownName", true);
        profile.set("birthDate", date);
        profile.set("names", json.createArrayNode());
        var facts = json.createObjectNode().put("relationshipType", "ANCESTOR_ASSERTION")
                .put("validFrom", "2000-01-01").put("assertedGenerations", 3);
        facts.set("validUntil", date.deepCopy().put("year", 2020));
        byte[] raw = workbook.write(Map.of("M1", profile),
                List.of(new GenealogyExcelWorkbook.RelationRow(2, "M1", "M2", facts)));
        var result = workbook.read(raw);
        assertThat(result.members().get(0).profile().path("birthDate")).isEqualTo(date);
        assertThat(result.members().get(0).profile().path("unknownName").booleanValue()).isTrue();
        assertThat(result.members().get(0).profile().path("names")).isEmpty();
        assertThat(result.relations()).hasSize(1);
        var relation = result.relations().get(0);
        assertThat(relation.from()).isEqualTo("M1");
        assertThat(relation.to()).isEqualTo("M2");
        assertThat(relation.facts().path("assertedGenerations").intValue()).isEqualTo(3);
        assertThat(relation.facts().at("/validFrom/year").intValue()).isEqualTo(2000);
        assertThat(relation.facts().path("validUntil")).isEqualTo(facts.path("validUntil"));
    }

    private byte[] mutate(Consumer<XSSFWorkbook> change) throws Exception {
        byte[] valid = workbook.write(Map.of("M1", json.createObjectNode().put("fullName", "Synthetic")), List.of());
        try (var xlsx = new XSSFWorkbook(new ByteArrayInputStream(valid)); var out = new ByteArrayOutputStream()) {
            change.accept(xlsx);
            xlsx.write(out);
            return out.toByteArray();
        }
    }

    private byte[] archive(List<String> names, int expandedBytes) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            for (String name : names) {
                zip.putNextEntry(new ZipEntry(name));
                byte[] chunk = new byte[8192];
                for (int written = 0; written < expandedBytes; written += chunk.length) {
                    zip.write(chunk, 0, Math.min(chunk.length, expandedBytes - written));
                }
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
}
