package com.company.project.module.moderation.dto.request;

import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.support.ReportInput;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Set;
import java.util.UUID;

public record CreateReportRequest(UUID requestId, ReportTargetRequest target, String reasonCode,
        String description, boolean concernsOwner) {
    public static CreateReportRequest parse(String raw) {
        JsonNode node = ReportInput.parse(raw, Set.of("requestId", "target", "reasonCode", "description", "concernsOwner"));
        String key = ReportInput.text(node, "requestId", 36, 36);
        UUID id;
        try {
            id = UUID.fromString(key);
            if (!id.toString().equalsIgnoreCase(key)) {
                throw ReportException.invalid();
            }
        } catch (IllegalArgumentException error) {
            throw ReportException.invalid();
        }
        ReportTargetRequest target = ReportTargetRequest.parse(node.get("target"));
        String reason = ReportInput.text(node, "reasonCode", 1, 64);
        Set<String> allowed = switch (target.type()) {
            case CLAN_WEBSITE, POST -> Set.of("CONTENT_INACCURACY", "PRIVACY_CONCERN", "INAPPROPRIATE_CONTENT", "OTHER");
            case FAMILY_MEMBER -> Set.of("PROFILE_INACCURACY", "DUPLICATE_PROFILE", "PRIVACY_CONCERN", "OTHER");
            case FAMILY_RELATIONSHIP -> Set.of("RELATIONSHIP_INACCURACY", "INVALID_RELATIONSHIP", "PRIVACY_CONCERN", "OTHER");
        };
        if (!allowed.contains(reason) || !node.has("concernsOwner") || !node.get("concernsOwner").isBoolean()) {
            throw ReportException.invalid();
        }
        return new CreateReportRequest(id, target, reason, ReportInput.text(node, "description", 10, 4000),
                node.get("concernsOwner").booleanValue());
    }

    public ObjectNode semanticInput() {
        ObjectMapper json = new ObjectMapper();
        ObjectNode input = json.createObjectNode();
        input.set("target", json.valueToTree(target));
        input.put("reasonCode", reasonCode);
        input.put("description", description);
        input.put("concernsOwner", concernsOwner);
        return input;
    }
}
