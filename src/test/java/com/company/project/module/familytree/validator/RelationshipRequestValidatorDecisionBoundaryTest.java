package com.company.project.module.familytree.validator;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.dto.request.CreateFamilyRelationshipRequest;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipType;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

class RelationshipRequestValidatorDecisionBoundaryTest {
    private final RelationshipRequestValidator validator = new RelationshipRequestValidator(mock(Validator.class));
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void patchShapeRejectsNullNonObjectSmallMissingWrongAndOverflowVersions() throws Exception {
        assertBadPatch(null);
        assertBadPatch(json.readTree("[]"));
        assertBadPatch(json.readTree("{\"expectedVersion\":1}"));
        assertBadPatch(json.readTree("{\"name\":\"x\",\"other\":1}"));
        assertBadPatch(json.readTree("{\"expectedVersion\":\"1\",\"episode\":\"x\"}"));
        assertBadPatch(json.readTree("{\"expectedVersion\":9223372036854775808,\"episode\":\"x\"}"));

        validator.requirePatchShape(json.readTree("{\"expectedVersion\":0,\"episode\":\"x\"}"));
    }

    @Test
    void episodeRulesRejectPartnershipStateOnParentEpisodeAndBlankEpisode() {
        CreateFamilyRelationshipRequest request = request(RelationshipType.PARENT_CHILD);
        request.setPartnershipState(PartnershipState.ACTIVE);
        assertThatThrownBy(() -> validator.validateEpisodeRules(request, true, "bio"))
                .isInstanceOf(BadRequestException.class);

        request.setPartnershipState(null);
        assertThatThrownBy(() -> validator.validateEpisodeRules(request, false, " "))
                .isInstanceOf(BadRequestException.class);

        validator.validateEpisodeRules(request, true, "birth");
    }

    @Test
    void noEpisodeRejectsEitherEpisodeOrPartnershipState() {
        CreateFamilyRelationshipRequest withEpisode = request(RelationshipType.OTHER);
        withEpisode.setEpisode("episode");
        assertThatThrownBy(() -> validator.validateNoEpisode(withEpisode)).isInstanceOf(BadRequestException.class);

        CreateFamilyRelationshipRequest withState = request(RelationshipType.OTHER);
        withState.setPartnershipState(PartnershipState.UNKNOWN);
        assertThatThrownBy(() -> validator.validateNoEpisode(withState)).isInstanceOf(BadRequestException.class);

        validator.validateNoEpisode(request(RelationshipType.OTHER));
    }

    @Test
    void parentageKindAppliesOnlyToSupportedRelationshipFamilies() {
        CreateFamilyRelationshipRequest unsupported = request(RelationshipType.SPOUSE);
        unsupported.setParentageKind(ParentageKind.BIOLOGICAL);
        assertThatThrownBy(() -> validator.validateParentageKindApplicability(unsupported))
                .isInstanceOf(BadRequestException.class);

        for (RelationshipType type : new RelationshipType[]{
                RelationshipType.PARENT_CHILD, RelationshipType.SIBLING_ASSERTION, RelationshipType.ANCESTOR_ASSERTION}) {
            CreateFamilyRelationshipRequest supported = request(type);
            supported.setParentageKind(ParentageKind.LEGAL);
            validator.validateParentageKindApplicability(supported);
        }

        validator.validateParentageKindApplicability(request(RelationshipType.OTHER));
    }

    @Test
    void partnershipStateIsRequiredOnlyForSpouseAndPartner() {
        assertThatThrownBy(() -> validator.validatePartnershipRules(request(RelationshipType.SPOUSE)))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> validator.validatePartnershipRules(request(RelationshipType.PARTNER)))
                .isInstanceOf(BadRequestException.class);

        CreateFamilyRelationshipRequest spouse = request(RelationshipType.SPOUSE);
        spouse.setPartnershipState(PartnershipState.ACTIVE);
        validator.validatePartnershipRules(spouse);
        validator.validatePartnershipRules(request(RelationshipType.OTHER));
    }

    private CreateFamilyRelationshipRequest request(RelationshipType type) {
        CreateFamilyRelationshipRequest request = new CreateFamilyRelationshipRequest();
        request.setRelationshipType(type);
        return request;
    }

    private void assertBadPatch(com.fasterxml.jackson.databind.JsonNode body) {
        assertThatThrownBy(() -> validator.requirePatchShape(body)).isInstanceOf(BadRequestException.class);
    }
}
