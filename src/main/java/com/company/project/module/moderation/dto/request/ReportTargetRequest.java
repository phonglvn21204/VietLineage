package com.company.project.module.moderation.dto.request;

import com.company.project.module.moderation.enums.ReportTargetType;
import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.support.ReportInput;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Set;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReportTargetRequest(ReportTargetType type, Long treeId, Long memberId, Long relationshipId, String postSlug) {
    public static ReportTargetRequest parse(JsonNode node) {
        ReportInput.object(node, Set.of("type", "treeId", "memberId", "relationshipId", "postSlug"));
        ReportTargetType type;
        try {
            type = ReportTargetType.valueOf(ReportInput.text(node, "type", 1, 32));
        } catch (IllegalArgumentException error) {
            throw ReportException.unsupportedTarget();
        }
        Set<String> fields = switch (type) {
            case CLAN_WEBSITE -> Set.of("type");
            case POST -> Set.of("type", "postSlug");
            case FAMILY_MEMBER -> Set.of("type", "treeId", "memberId");
            case FAMILY_RELATIONSHIP -> Set.of("type", "treeId", "relationshipId");
        };
        ReportInput.object(node, fields);
        return switch (type) {
            case CLAN_WEBSITE -> new ReportTargetRequest(type, null, null, null, null);
            case POST -> {
                String slug = ReportInput.text(node, "postSlug", 3, 100);
                if (!slug.matches("[a-z0-9]+(?:-[a-z0-9]+)*")) {
                    throw ReportException.invalid();
                }
                yield new ReportTargetRequest(type, null, null, null, slug);
            }
            case FAMILY_MEMBER -> new ReportTargetRequest(type, ReportInput.number(node, "treeId", 1),
                    ReportInput.number(node, "memberId", 1), null, null);
            case FAMILY_RELATIONSHIP -> new ReportTargetRequest(type, ReportInput.number(node, "treeId", 1),
                    null, ReportInput.number(node, "relationshipId", 1), null);
        };
    }
}
