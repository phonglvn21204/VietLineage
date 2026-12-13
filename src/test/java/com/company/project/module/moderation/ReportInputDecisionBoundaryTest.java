package com.company.project.module.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.support.ReportInput;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;

class ReportInputDecisionBoundaryTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void parseAndObjectRejectEnvelopeAndAllowlistViolations() {
        assertInvalid(() -> ReportInput.parse(null, Set.of("x")));
        assertInvalid(() -> ReportInput.parse("x".repeat(8193), Set.of("x")));
        assertInvalid(() -> ReportInput.parse("[]", Set.of("x")));
        assertInvalid(() -> ReportInput.parse("{}", Set.of("x")));
        assertInvalid(() -> ReportInput.parse("{\"y\":1}", Set.of("x")));
        assertInvalid(() -> ReportInput.parse("{\"x\":1}{}", Set.of("x")));
        assertInvalid(() -> ReportInput.parse("{\"x\":1,\"x\":2}", Set.of("x")));
        assertThat(ReportInput.parse("{\"x\":1}", Set.of("x")).path("x").asInt()).isEqualTo(1);
    }

    @Test
    void textTrimsUnicodeSpaceAndEnforcesTypeLengthNulAndSurrogateValidity() {
        var node = json.createObjectNode().put("reason", "  valid  ");
        assertThat(ReportInput.text(node, "reason", 2, 10)).isEqualTo("valid");

        assertInvalid(() -> ReportInput.text(json.createObjectNode(), "reason", 1, 10));
        assertInvalid(() -> ReportInput.text(json.createObjectNode().put("reason", 1), "reason", 1, 10));
        assertInvalid(() -> ReportInput.text(json.createObjectNode().put("reason", " "), "reason", 1, 10));
        assertInvalid(() -> ReportInput.text(json.createObjectNode().put("reason", "123456"), "reason", 1, 5));
        assertInvalid(() -> ReportInput.text(json.createObjectNode().put("reason", "a\u0000b"), "reason", 1, 10));
        assertInvalid(() -> ReportInput.text(json.createObjectNode().put("reason", String.valueOf((char) 0xD800)), "reason", 1, 10));
        assertInvalid(() -> ReportInput.text(json.createObjectNode().put("reason", String.valueOf((char) 0xDC00)), "reason", 1, 10));
    }

    @Test
    void numberAndIdRequireIntegralConvertibleMinimumAndPositiveIdentity() {
        var body = json.createObjectNode().put("value", 5);
        assertThat(ReportInput.number(body, "value", 5)).isEqualTo(5);
        assertInvalid(() -> ReportInput.number(json.createObjectNode(), "value", 0));
        assertInvalid(() -> ReportInput.number(json.createObjectNode().put("value", 1.5), "value", 0));
        assertInvalid(() -> ReportInput.number(json.createObjectNode().put("value", -1), "value", 0));
        assertThat(ReportInput.id(1L)).isEqualTo(1L);
        assertInvalid(() -> ReportInput.id(null));
        assertInvalid(() -> ReportInput.id(0L));
    }

    @Test
    void mediaTypeQueryPageAndStatusAreStrict() {
        ReportInput.json("application/json; charset=UTF-8");
        assertThatThrownBy(() -> ReportInput.json(null)).isInstanceOf(ReportException.class);
        assertThatThrownBy(() -> ReportInput.json("text/plain")).isInstanceOf(ReportException.class);

        var query = new LinkedMultiValueMap<String, String>();
        assertThat(ReportInput.page(query, "page", 3)).isEqualTo(3);
        query.add("page", "12");
        assertThat(ReportInput.page(query, "page", 0)).isEqualTo(12);
        query.set("page", "-1");
        assertInvalid(() -> ReportInput.page(query, "page", 0));
        query.set("page", "999999999999");
        assertInvalid(() -> ReportInput.page(query, "page", 0));

        var bad = new LinkedMultiValueMap<String, String>();
        bad.add("unknown", "1");
        assertInvalid(() -> ReportInput.query(bad, Set.of("page"), null));
        assertInvalid(() -> ReportInput.query(new LinkedMultiValueMap<>(), Set.of(), "{}"));
    }

    private void assertInvalid(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(ReportException.class);
    }
}
