package com.company.project.module.familytree.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.dto.request.GenealogyImportCommands;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GenealogyImportInputDecisionBoundaryTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void validCreateAndCommandPayloadsPreserveExplicitBusinessFields() {
        ObjectNode create = json.createObjectNode();
        create.put("sourceTreeId", 11);
        create.put("targetClanId", 22);
        create.putArray("fields").add("fullName").add("birthDate");
        create.putArray("evidenceIds").add(31);
        create.putArray("excludedMemberIds").add(41);

        var parsed = GenealogyImportInput.parse(
                create, "create", json, GenealogyImportCommands.Create.class);

        assertThat(parsed.sourceTreeId()).isEqualTo(11L);
        assertThat(parsed.targetClanId()).isEqualTo(22L);
        assertThat(parsed.fields()).containsExactly("fullName", "birthDate");
        assertThat(parsed.evidenceIds()).containsExactly(31L);
        assertThat(parsed.excludedMemberIds()).containsExactly(41L);

        ObjectNode confirm = json.createObjectNode();
        confirm.put("expectedVersion", 7);
        confirm.put("previewHash", "abc");
        confirm.put("side", "SOURCE");
        var command = GenealogyImportInput.parse(
                confirm, "confirm", json, GenealogyImportCommands.Command.class);
        assertThat(command.expectedVersion()).isEqualTo(7);
        assertThat(command.previewHash()).isEqualTo("abc");
        assertThat(command.side()).isEqualTo("SOURCE");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "NON_OBJECT", "UNKNOWN_FIELD", "MISSING_SOURCE_TREE", "MISSING_TARGET_CLAN",
            "ZERO_SOURCE_TREE", "NEGATIVE_TARGET_CLAN"
    })
    void createRejectsMalformedAuthorityOrReferenceShape(String scenario) {
        JsonNode body;
        if (scenario.equals("NON_OBJECT")) {
            body = json.createArrayNode();
        } else {
            ObjectNode object = json.createObjectNode();
            object.put("sourceTreeId", 11);
            object.put("targetClanId", 22);
            object.putArray("fields").add("fullName");
            switch (scenario) {
                case "UNKNOWN_FIELD" -> object.put("ownerId", 1);
                case "MISSING_SOURCE_TREE" -> object.remove("sourceTreeId");
                case "MISSING_TARGET_CLAN" -> object.remove("targetClanId");
                case "ZERO_SOURCE_TREE" -> object.put("sourceTreeId", 0);
                case "NEGATIVE_TARGET_CLAN" -> object.put("targetClanId", -1);
                default -> throw new IllegalArgumentException(scenario);
            }
            body = object;
        }

        assertInvalid(() -> GenealogyImportInput.parse(
                body, "create", json, GenealogyImportCommands.Create.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "MISSING_VERSION", "NEGATIVE_VERSION", "STRING_VERSION", "UNKNOWN_FIELD"
    })
    void nonCreateActionsRequireCurrentNumericVersionAndAllowlistedFields(String scenario) {
        ObjectNode body = json.createObjectNode();
        body.put("expectedVersion", 0);
        body.put("previewHash", "hash");
        body.put("side", "SOURCE");
        switch (scenario) {
            case "MISSING_VERSION" -> body.remove("expectedVersion");
            case "NEGATIVE_VERSION" -> body.put("expectedVersion", -1);
            case "STRING_VERSION" -> body.put("expectedVersion", "0");
            case "UNKNOWN_FIELD" -> body.put("targetUserId", 99);
            default -> throw new IllegalArgumentException(scenario);
        }

        assertInvalid(() -> GenealogyImportInput.parse(
                body, "confirm", json, GenealogyImportCommands.Command.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "ID_STRING", "ID_ZERO", "ID_TOO_LARGE", "IDS_NOT_ARRAY",
            "IDS_DUPLICATE", "IDS_ZERO", "IDS_STRING"
    })
    void nestedReferenceValidationRejectsAmbiguousOrDuplicateIds(String scenario) {
        ObjectNode body = json.createObjectNode();
        body.put("expectedVersion", 0);
        body.put("side", "TARGET");
        body.put("targetTreeId", 10);
        body.putArray("fields").add("fullName");
        ArrayNode members = body.putArray("memberIds");
        members.add(1);
        switch (scenario) {
            case "ID_STRING" -> body.put("targetTreeId", "10");
            case "ID_ZERO" -> body.put("targetTreeId", 0);
            case "ID_TOO_LARGE" -> body.set("targetTreeId", json.getNodeFactory().numberNode(
                    new java.math.BigInteger("9223372036854775808")));
            case "IDS_NOT_ARRAY" -> body.put("memberIds", 1);
            case "IDS_DUPLICATE" -> members.add(1);
            case "IDS_ZERO" -> members.removeAll().add(0);
            case "IDS_STRING" -> members.removeAll().add("1");
            default -> throw new IllegalArgumentException(scenario);
        }

        assertInvalid(() -> GenealogyImportInput.parse(
                body, "disclosure", json, GenealogyImportCommands.Disclosure.class));
    }

    @Test
    void nullChoiceInsideFieldsObjectIsRejectedBeforeMapping() {
        ObjectNode body = json.createObjectNode();
        body.put("expectedVersion", 0);
        ArrayNode members = body.putArray("members");
        ObjectNode member = members.addObject();
        member.put("sourceId", 1);
        member.putObject("fields").putNull("fullName");

        assertInvalid(() -> GenealogyImportInput.parse(
                body, "plan", json, GenealogyImportCommands.Plan.class));
    }

    @Test
    void excessiveTextArrayAndDepthAreRejectedWithoutDeserializing() {
        ObjectNode longText = json.createObjectNode();
        longText.put("expectedVersion", 0);
        longText.put("reason", "x".repeat(5001));
        assertInvalid(() -> GenealogyImportInput.parse(
                longText, "cancel", json, GenealogyImportCommands.Command.class));

        ObjectNode hugeArray = json.createObjectNode();
        hugeArray.put("expectedVersion", 0);
        ArrayNode ids = hugeArray.putArray("memberIds");
        for (int i = 1; i <= 10001; i++) {
            ids.add(i);
        }
        assertInvalid(() -> GenealogyImportInput.parse(
                hugeArray, "disclosure", json, GenealogyImportCommands.Disclosure.class));

        ObjectNode deep = json.createObjectNode();
        deep.put("expectedVersion", 0);
        ArrayNode deepMembers = deep.putArray("members");
        ObjectNode current = deepMembers.addObject();
        for (int i = 0; i < 14; i++) {
            current = current.putObject("x");
        }
        assertInvalid(() -> GenealogyImportInput.parse(
                deep, "plan", json, GenealogyImportCommands.Plan.class));
    }

    @Test
    void nullElementsInsideArraysAreRejected() {
        ObjectNode body = json.createObjectNode();
        body.put("expectedVersion", 0);
        body.putArray("memberIds").addNull();

        assertInvalid(() -> GenealogyImportInput.parse(
                body, "disclosure", json, GenealogyImportCommands.Disclosure.class));
    }

    private void assertInvalid(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(BadRequestException.class);
    }
}
