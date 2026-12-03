package com.company.project.module.familytree.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.common.exception.BadRequestException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class PatchRequestParserTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void strictParserCopiesBaseAndRejectsUnknownFieldsAndScalarCoercion() throws Exception {
        mapper.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        ObjectMapper strict = PatchRequestParser.strict(mapper, false);

        assertThat(mapper.isEnabled(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)).isFalse();
        assertThat(strict.isEnabled(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)).isTrue();
        assertThat(
                        PatchRequestParser.parse(
                                mapper, node("{\"count\":2,\"name\":\"ok\"}"), false, Payload.class, "bad"))
                .isEqualTo(new Payload(2, "ok"));

        assertThatThrownBy(
                        () ->
                                PatchRequestParser.parse(
                                        mapper,
                                        node("{\"count\":2,\"unknown\":true}"),
                                        false,
                                        Payload.class,
                                        "invalid payload"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("invalid payload");
        assertThatThrownBy(
                        () ->
                                PatchRequestParser.parse(
                                        mapper,
                                        node("{\"count\":\"2\",\"name\":\"ok\"}"),
                                        false,
                                        Payload.class,
                                        "invalid payload"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void nullPrimitivePolicyIsConfigurable() throws Exception {
        JsonNode nullCount = node("{\"count\":null,\"name\":\"ok\"}");

        assertThat(PatchRequestParser.parse(mapper, nullCount, false, Payload.class, "bad").count())
                .isZero();
        assertThatThrownBy(
                        () ->
                                PatchRequestParser.parse(
                                        mapper, nullCount, true, Payload.class, "null primitive"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("null primitive");
    }

    private JsonNode node(String json) throws Exception {
        return mapper.readTree(json);
    }

    private record Payload(int count, String name) {}
}
