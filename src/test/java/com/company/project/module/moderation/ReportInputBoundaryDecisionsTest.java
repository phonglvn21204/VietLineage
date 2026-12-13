package com.company.project.module.moderation;

import com.company.project.module.moderation.enums.ReportStatus;
import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.support.ReportInput;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReportInputBoundaryDecisionsTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void parserRequiresOneAllowedNonemptyObject() throws Exception {
        assertThat(ReportInput.parse("{\"x\":1}", Set.of("x")).get("x").intValue()).isEqualTo(1);
        for (String raw : new String[]{null, "[]", "{}", "null", "{\"unknown\":1}",
                "{\"x\":1}{}", "{\"x\":1,\"x\":2}", " ".repeat(8193)}) {
            assertThatThrownBy(() -> ReportInput.parse(raw, Set.of("x"))).isInstanceOf(ReportException.class);
        }
        assertThatThrownBy(() -> ReportInput.object(null, Set.of("x"))).isInstanceOf(ReportException.class);
    }

    @Test
    void textAndNumbersRejectCoercionOverflowAndInvalidUnicode() throws Exception {
        assertThat(ReportInput.text(json.readTree("{\"name\":\"  A😀  \"}"), "name", 2, 2))
                .isEqualTo("A😀");
        for (String raw : new String[]{"null", "5", "\"x\"", "\"" + "x".repeat(5) + "\"",
                "\"bad\\u0000name\"", "\"bad\\ud800\"", "\"bad\\udc00\""}) {
            var node = json.readTree("{\"name\":" + raw + "}");
            assertThatThrownBy(() -> ReportInput.text(node, "name", 2, 4)).isInstanceOf(ReportException.class);
        }
        for (String raw : new String[]{"null", "1.5", "-1", "9223372036854775808", "\"1\""}) {
            var node = json.readTree("{\"id\":" + raw + "}");
            assertThatThrownBy(() -> ReportInput.number(node, "id", 0)).isInstanceOf(ReportException.class);
        }
        assertThat(ReportInput.number(json.readTree("{\"id\":0}"), "id", 0)).isZero();
        assertThatThrownBy(() -> ReportInput.id(null)).isInstanceOf(ReportException.class);
        assertThatThrownBy(() -> ReportInput.id(0L)).isInstanceOf(ReportException.class);
        assertThat(ReportInput.id(1L)).isEqualTo(1L);
    }

    @Test
    void mediaAndQueryConstraintsRejectAmbiguousInput() {
        ReportInput.json("application/json;charset=UTF-8");
        for (String type : new String[]{null, "text/plain", "not a media type"}) {
            assertThatThrownBy(() -> ReportInput.json(type)).isInstanceOf(ReportException.class);
        }
        var query = new LinkedMultiValueMap<String, String>();
        assertThat(ReportInput.page(query, "page", 3)).isEqualTo(3);
        assertThat(ReportInput.status(query)).isNull();
        ReportInput.query(query, Set.of("page"), null);
        query.add("page", "2");
        assertThat(ReportInput.page(query, "page", 3)).isEqualTo(2);
        assertThatThrownBy(() -> ReportInput.query(query, Set.of("page"), "body"))
                .isInstanceOf(ReportException.class);
        query.add("page", "3");
        assertThatThrownBy(() -> ReportInput.query(query, Set.of("page"), null))
                .isInstanceOf(ReportException.class);
        query.clear();
        query.add("unknown", "1");
        assertThatThrownBy(() -> ReportInput.query(query, Set.of("page"), null))
                .isInstanceOf(ReportException.class);
        query.clear();
        for (String raw : new String[]{"-1", "1.0", "999999999999"}) {
            query.set("page", raw);
            assertThatThrownBy(() -> ReportInput.page(query, "page", 3)).isInstanceOf(ReportException.class);
        }
        query.set("page", "0");
        query.set("status", ReportStatus.PENDING.name());
        assertThat(ReportInput.status(query)).isEqualTo(ReportStatus.PENDING);
        query.set("status", "NOT_A_STATUS");
        assertThatThrownBy(() -> ReportInput.status(query)).isInstanceOf(ReportException.class);
    }

    @Test
    void missingValueAndUnpairedSurrogateCannotBeCoerced() {
        ObjectNode node = json.createObjectNode();
        node.put("name", "A\uD800X");
        assertThatThrownBy(() -> ReportInput.text(node, "name", 1, 10))
                .isInstanceOf(ReportException.class);
        var query = new LinkedMultiValueMap<String, String>();
        query.put("page", java.util.List.of());
        assertThatThrownBy(() -> ReportInput.page(query, "page", 1))
                .isInstanceOf(ReportException.class);
        query.put("status", java.util.List.of());
        assertThatThrownBy(() -> ReportInput.status(query))
                .isInstanceOf(ReportException.class);
    }
}
