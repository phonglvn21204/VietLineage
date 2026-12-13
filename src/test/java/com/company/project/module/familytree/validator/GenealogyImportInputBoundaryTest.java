package com.company.project.module.familytree.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.dto.request.GenealogyImportCommands;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GenealogyImportInputBoundaryTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    @ParameterizedTest
    @MethodSource("invalidCreates")
    void creationRejectsAmbiguousIdentifiersAndUnsupportedDisclosure(String body) throws Exception {
        JsonNode payload = body == null ? null : JSON.readTree(body);
        assertThatThrownBy(() -> GenealogyImportInput.parse(payload, "create", JSON,
                GenealogyImportCommands.Create.class)).isInstanceOf(BadRequestException.class);
    }

    static Stream<String> invalidCreates() {
        return Stream.of(null, "null", "[]", "{}", "{\"sourceTreeId\":1}",
                "{\"sourceTreeId\":1,\"targetClanId\":2,\"unexpected\":true}",
                "{\"sourceTreeId\":0,\"targetClanId\":2}",
                "{\"sourceTreeId\":1,\"targetClanId\":-1}",
                "{\"sourceTreeId\":\"1\",\"targetClanId\":2}",
                "{\"sourceTreeId\":1.0,\"targetClanId\":2}",
                "{\"sourceTreeId\":9223372036854775808,\"targetClanId\":2}",
                "{\"sourceTreeId\":1,\"targetClanId\":2,\"evidenceIds\":1}",
                "{\"sourceTreeId\":1,\"targetClanId\":2,\"evidenceIds\":[1,1]}",
                "{\"sourceTreeId\":1,\"targetClanId\":2,\"evidenceIds\":[null]}",
                "{\"sourceTreeId\":1,\"targetClanId\":2,\"evidenceIds\":[0]}",
                "{\"sourceTreeId\":1,\"targetClanId\":2,\"evidenceIds\":[\"1\"]}",
                "{\"sourceTreeId\":1,\"targetClanId\":2,\"evidenceIds\":[9223372036854775808]}",
                "{\"sourceTreeId\":1,\"targetClanId\":2,\"fields\":[null]}");
    }

    @Test
    void creationPreservesSelectedScopeAndDoesNotCoerceIds() throws Exception {
        var payload = JSON.readTree("{\"sourceTreeId\":1,\"sourceBranchId\":3,\"targetClanId\":9223372036854775807,"
                + "\"fields\":[\"fullName\",\"birthDate\"],\"evidenceIds\":[2,4],\"excludedMemberIds\":[5]}");
        var result = GenealogyImportInput.parse(payload, "create", JSON, GenealogyImportCommands.Create.class);
        assertThat(result.sourceTreeId()).isEqualTo(1L);
        assertThat(result.sourceBranchId()).isEqualTo(3L);
        assertThat(result.targetClanId()).isEqualTo(Long.MAX_VALUE);
        assertThat(result.fields()).containsExactly("fullName", "birthDate");
        assertThat(result.evidenceIds()).containsExactly(2L, 4L);
        assertThat(result.excludedMemberIds()).containsExactly(5L);
        assertThat(payload.path("evidenceIds").size()).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"disclosure", "plan", "confirm", "execute", "cancel", "preview"})
    void everyMutationRequiresAnExplicitNonnegativeVersion(String action) throws Exception {
        for (String raw : new String[]{"{}", "{\"expectedVersion\":null}", "{\"expectedVersion\":-1}",
                "{\"expectedVersion\":1.5}", "{\"expectedVersion\":\"1\"}",
                "{\"expectedVersion\":9223372036854775808}"}) {
            JsonNode payload = JSON.readTree(raw);
            assertThatThrownBy(() -> GenealogyImportInput.parse(payload, action, JSON, JsonNode.class))
                    .as("action=%s, payload=%s", action, raw).isInstanceOf(BadRequestException.class);
        }
        JsonNode result = GenealogyImportInput.parse(JSON.readTree("{\"expectedVersion\":0}"), action, JSON, JsonNode.class);
        assertThat(result.path("expectedVersion").longValue()).isZero();
    }

    @ParameterizedTest
    @MethodSource("invalidPlans")
    void planningBoundsNestedInputsBeforePersistingAnything(JsonNode payload) {
        assertThatThrownBy(() -> GenealogyImportInput.parse(payload, "plan", JSON,
                GenealogyImportCommands.Plan.class)).isInstanceOf(BadRequestException.class);
    }

    static Stream<Arguments> invalidPlans() throws Exception {
        ObjectNode oversized = JSON.createObjectNode().put("expectedVersion", 0);
        var members = oversized.putArray("members");
        for (int i = 0; i < 10001; i++) {
            members.addObject().put("sourceId", i + 1);
        }
        ObjectNode deep = JSON.createObjectNode().put("expectedVersion", 0);
        ObjectNode cursor = deep.putObject("dependencies");
        for (int i = 0; i < 14; i++) {
            cursor = cursor.putObject("nested");
        }
        return Stream.of(
                Arguments.of(oversized), Arguments.of(deep),
                Arguments.of(JSON.readTree("{\"expectedVersion\":0,\"members\":[{\"sourceId\":1,\"fields\":{\"fullName\":null}}]}")),
                Arguments.of(JSON.readTree("{\"expectedVersion\":0,\"members\":[{\"sourceId\":1,\"identityReason\":\""
                        + "x".repeat(5001) + "\"}]}")),
                Arguments.of(JSON.readTree("{\"expectedVersion\":0,\"members\":[{\"sourceId\":1,\"identityEvidenceIds\":[2,2]}]}")));
    }

    @Test
    void fieldChoicesRetainTheirEvidenceAndReasonAtTheTextLimit() throws Exception {
        String reason = "x".repeat(5000);
        ObjectNode payload = JSON.createObjectNode().put("expectedVersion", Long.MAX_VALUE);
        var choice = payload.putArray("members").addObject().put("sourceId", 1).put("targetId", 2);
        choice.putObject("fields").putObject("fullName").put("take", "SOURCE").put("reason", reason)
                .putArray("evidenceIds").add(3);
        var result = GenealogyImportInput.parse(payload, "plan", JSON, GenealogyImportCommands.Plan.class);
        assertThat(result.expectedVersion()).isEqualTo(Long.MAX_VALUE);
        var member = result.members().get(0);
        assertThat(member.sourceId()).isEqualTo(1L);
        assertThat(member.targetId()).isEqualTo(2L);
        assertThat(member.fields().get("fullName").take()).isEqualTo("SOURCE");
        assertThat(member.fields().get("fullName").reason()).isEqualTo(reason);
        assertThat(member.fields().get("fullName").evidenceIds()).containsExactly(3L);
    }
}
