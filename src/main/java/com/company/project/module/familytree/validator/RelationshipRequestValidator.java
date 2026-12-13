package com.company.project.module.familytree.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.dto.request.CreateFamilyRelationshipRequest;
import com.company.project.module.familytree.enums.RelationshipType;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.validation.Validator;
import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.stereotype.Component;

/** Validates relationship request shapes and field applicability rules. */
@Component
public class RelationshipRequestValidator {
    private final Validator validator;

    public RelationshipRequestValidator(Validator validator) {
        this.validator = validator;
    }

    public void validateRequest(CreateFamilyRelationshipRequest data) {
        if (!validator.validate(data).isEmpty()) {
            throw new BadRequestException("Invalid relationship");
        }
        if (data.getHistoricalRecordReason() != null
                && (data.getHistoricalRecordReason().isBlank()
                        || !RelationshipType.isPartnership(data.getRelationshipType()))) {
            throw new BadRequestException("Historical record requires a partnership and a nonblank reason");
        }
        if (data.getHistoricalRecordReason() != null && data.getValidFrom() != null) {
            data.getValidFrom().validate();
            if (data.getValidFrom().earliest() != null && data.getValidFrom().earliest()
                    .isAfter(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")))) {
                throw new BadRequestException("A historical event cannot start in the future");
            }
        }
    }

    public void requirePatchShape(JsonNode body) {
        if (body == null
                || !body.isObject()
                || body.size() < 2
                || !body.has("expectedVersion")
                || !body.get("expectedVersion").isIntegralNumber()
                || !body.get("expectedVersion").canConvertToLong()) {
            throw new BadRequestException("Provide a relationship change and expectedVersion");
        }
    }

    public <T> T parsePatch(ObjectMapper json, ObjectNode merged, Class<T> type) {
        return PatchRequestParser.parse(
                json, merged, false, type, "Invalid relationship field");
    }

    public void validateEpisodeRules(
            CreateFamilyRelationshipRequest data, boolean parentEpisode, String episode) {
        if (parentEpisode && data.getPartnershipState() != null) {
            throw new BadRequestException("Partnership state requires SPOUSE/PARTNER");
        }
        if (episode.isBlank()) {
            throw new BadRequestException("Episode cannot be blank");
        }
    }

    public void validateNoEpisode(CreateFamilyRelationshipRequest data) {
        if (data.getEpisode() != null || data.getPartnershipState() != null) {
            throw new BadRequestException(
                    "Episode requires partnership or adoptive/legal parentage");
        }
    }

    public void validateParentageKindApplicability(CreateFamilyRelationshipRequest data) {
        if (data.getRelationshipType() != RelationshipType.PARENT_CHILD
                && data.getRelationshipType() != RelationshipType.SIBLING_ASSERTION
                && data.getRelationshipType() != RelationshipType.ANCESTOR_ASSERTION
                && data.getParentageKind() != null) {
            throw new BadRequestException("Parentage kind does not apply to this relationship");
        }
    }

    public void validatePartnershipRules(CreateFamilyRelationshipRequest data) {
        if (RelationshipType.isPartnership(data.getRelationshipType()) && data.getPartnershipState() == null) {
            throw new BadRequestException("Partnership state is required for SPOUSE/PARTNER");
        }
    }
}
