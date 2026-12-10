package com.company.project.module.familytree.support;

import com.company.project.common.exception.BadRequestException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GenealogyExcelWorkbookTest {
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private final GenealogyExcelWorkbook workbook = new GenealogyExcelWorkbook(json);

    @Test
    void roundTripPreservesVietnameseAndLiteralFormulaLikeText() {
        var profile = json.createObjectNode().put("fullName", "Đặng Văn An")
                .put("lifeStatus", "DECEASED").put("biography", "=1+1");
        profile.set("deathAnniversary", json.createObjectNode().put("calendar", "LUNAR")
                .put("precision", "DAY").put("qualifier", "EXACT").put("month", 2).put("day", 30)
                .put("leapMonth", false));
        var raw = workbook.write(Map.of("M1", profile), List.of());
        var parsed = workbook.read(raw);
        assertThat(parsed.members()).hasSize(1);
        assertThat(parsed.members().get(0).profile()).isEqualTo(profile);
    }

    @Test
    void rejectsFormulaCellAndNonXlsx() throws Exception {
        byte[] template = workbook.write(Map.of(), List.of());
        byte[] unsafe;
        try (var xlsx = new XSSFWorkbook(new ByteArrayInputStream(template));
                var out = new ByteArrayOutputStream()) {
            var row = xlsx.getSheet("Members").createRow(1);
            row.createCell(0).setCellValue("M1");
            row.createCell(1).setCellFormula("1+1");
            xlsx.write(out);
            unsafe = out.toByteArray();
        }
        assertThatThrownBy(() -> workbook.read(unsafe)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> workbook.read(new byte[]{1, 2, 3, 4})).isInstanceOf(BadRequestException.class);
    }
}
