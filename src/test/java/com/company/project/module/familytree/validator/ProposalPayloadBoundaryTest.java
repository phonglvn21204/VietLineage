package com.company.project.module.familytree.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.dto.request.CreateFamilyMemberRequest;
import com.company.project.module.familytree.dto.request.ProposalRequest;
import com.company.project.module.familytree.enums.ProposalAction;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProposalPayloadBoundaryTest {
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private final ProposalPayloadValidator input = new ProposalPayloadValidator(JSON, FACTORY.getValidator());

    @AfterAll
    static void closeValidationFactory() {
        FACTORY.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "0", "\"text\""})
    void proposalsRequireAnObjectPayload(String raw) throws Exception {
        JsonNode payload = JSON.readTree(raw);
        assertThatThrownBy(() -> input.checkShape(payload)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void serializedPayloadLimitIncludesJsonStructure() {
        var limit = JSON.createObjectNode().put("x", "a".repeat(32760));
        assertThat(limit.toString()).hasSize(32768);
        assertThatCode(() -> input.checkShape(limit)).doesNotThrowAnyException();
        limit.put("x", "a".repeat(32761));
        assertThatThrownBy(() -> input.checkShape(limit)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void creatingAndChangingAnExistingRelationshipHaveDifferentTargetContracts() throws Exception {
        ProposalRequest request = new ProposalRequest();
        var create = JSON.createObjectNode().put("fromMemberId", 1).put("toMemberId", 2);
        assertThatCode(() -> input.checkCreateRelationship(request, create)).doesNotThrowAnyException();
        request.setTargetId(7L);
        assertThatThrownBy(() -> input.checkCreateRelationship(request, create)).isInstanceOf(BadRequestException.class);
        request.setTargetId(null);
        create.putNull("status");
        assertThatThrownBy(() -> input.checkCreateRelationship(request, create)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> input.checkPatchMember(request)).isInstanceOf(BadRequestException.class);
        request.setTargetId(7L);
        assertThatCode(() -> input.checkPatchMember(request)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"sourceNote\":\"changed\"}", "{\"expectedVersion\":0}",
            "{\"expectedVersion\":null,\"sourceNote\":\"changed\"}",
            "{\"expectedVersion\":\"0\",\"sourceNote\":\"changed\"}",
            "{\"expectedVersion\":0.5,\"sourceNote\":\"changed\"}",
            "{\"expectedVersion\":9223372036854775808,\"sourceNote\":\"changed\"}",
            "{\"expectedVersion\":-1,\"sourceNote\":\"changed\"}",
            "{\"expectedVersion\":0,\"status\":null}"})
    void relationshipChangesCannotSmuggleReviewStatusOrOmitTheVersion(String raw) throws Exception {
        ProposalRequest request = new ProposalRequest();
        request.setTargetId(7L);
        JsonNode payload = JSON.readTree(raw);
        assertThatThrownBy(() -> input.checkPatchRelationship(request, payload)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void validPatchRequiresItsTargetAndRetainsTheExactVersion() throws Exception {
        ProposalRequest request = new ProposalRequest();
        JsonNode payload = JSON.readTree("{\"expectedVersion\":9223372036854775807,\"sourceNote\":\"changed\"}");
        assertThatThrownBy(() -> input.checkPatchRelationship(request, payload)).isInstanceOf(BadRequestException.class);
        request.setTargetId(9L);
        assertThatCode(() -> input.checkPatchRelationship(request, payload)).doesNotThrowAnyException();
        assertThat(payload.path("expectedVersion").longValue()).isEqualTo(Long.MAX_VALUE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"familyTreeId\":1,\"fullName\":\"\"}",
            "{\"familyTreeId\":1,\"fullName\":\"Synthetic\",\"gender\":\"INVALID\"}",
            "{\"familyTreeId\":1,\"fullName\":\"Synthetic\",\"unknown\":true}",
            "{\"familyTreeId\":1,\"fullName\":\"Synthetic\",\"generationLevel\":\"2\"}"})
    void parsingRejectsInvalidShapesAndTypeCoercion(String raw) throws Exception {
        JsonNode payload = JSON.readTree(raw);
        assertThatThrownBy(() -> input.parse(payload, CreateFamilyMemberRequest.class)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void validatedProposalAndStoredJsonRoundTripPreserveBusinessFields() throws Exception {
        var payload = JSON.readTree("{\"familyTreeId\":1,\"fullName\":\"Synthetic member\",\"gender\":\"FEMALE\"}");
        var result = input.parse(payload, CreateFamilyMemberRequest.class);
        assertThat(result.getFamilyTreeId()).isEqualTo(1L);
        assertThat(result.getFullName()).isEqualTo("Synthetic member");
        assertThat(input.stored(payload.toString())).isEqualTo(payload);
        for (ProposalAction action : ProposalAction.values()) {
            assertThatCode(() -> input.requireAction(action)).doesNotThrowAnyException();
        }
        assertThatThrownBy(() -> input.requireAction(null)).isInstanceOf(BadRequestException.class);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"{", "not json"})
    void malformedStoredPayloadCannotBeApplied(String raw) {
        assertThatThrownBy(() -> input.stored(raw)).isInstanceOf(BadRequestException.class);
    }
}
