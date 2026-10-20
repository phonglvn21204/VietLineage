package com.company.project.module.familytree.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.dto.request.ProposalRequest;
import com.company.project.module.familytree.enums.ProposalAction;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.validation.Validator;

import org.springframework.stereotype.Component;

/** Validates proposal shape and payload rules before a proposal is stored or applied. */
@Component
public class ProposalPayloadValidator {
    private static final int MAX_PAYLOAD_CHARS = 32768;

    private final ObjectMapper json;
    private final Validator validator;

    public ProposalPayloadValidator(ObjectMapper json, Validator validator) {
        this.json = json;
        this.validator = validator;
    }

    public void checkShape(JsonNode payload) {
        if (!payload.isObject() || payload.toString().length() > MAX_PAYLOAD_CHARS) {
            throw new BadRequestException("Invalid proposal payload size");
        }
    }

    public void checkPatchMember(ProposalRequest request) {
        if (request.getTargetId() == null) {
            throw new BadRequestException("targetId is required");
        }
    }

    public void checkCreateRelationship(ProposalRequest request, JsonNode payload) {
        if (request.getTargetId() != null || payload.has("status")) {
            throw new BadRequestException(
                    "New relationship proposals cannot set targetId/status");
        }
    }

    public void checkPatchRelationship(ProposalRequest request, JsonNode payload) {
        if (request.getTargetId() == null
                || payload.has("status")
                || payload.size() < 2
                || !payload.has("expectedVersion")
                || !payload.get("expectedVersion").isIntegralNumber()
                || !payload.get("expectedVersion").canConvertToLong()
                || payload.get("expectedVersion").asLong(-1) < 0) {
            throw new BadRequestException("Provide targetId/version without status");
        }
    }

    public <T> T parse(JsonNode payload, Class<T> type) {
        try {
            T result = PatchRequestParser.strict(json, false).treeToValue(payload, type);
            if (!validator.validate(result).isEmpty()) {
                throw new IllegalArgumentException();
            }
            return result;
        } catch (Exception ex) {
            throw new BadRequestException("Invalid proposal payload");
        }
    }

    public void requireAction(ProposalAction action) {
        if (action == null) {
            throw new BadRequestException("Legacy proposal requires explicit re-submission");
        }
    }

    public JsonNode stored(String payloadJson) {
        try {
            return json.readTree(payloadJson);
        } catch (Exception ex) {
            throw new BadRequestException("Invalid stored proposal");
        }
    }
}
