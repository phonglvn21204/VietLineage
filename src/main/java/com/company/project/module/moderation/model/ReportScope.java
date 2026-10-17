package com.company.project.module.moderation.model;

public record ReportScope(Long id, Long reporterId, Long clanId, String targetType, Long targetId,
        Long liveClanId, Long liveTreeId, Long liveWebsiteId, Long livePostId, Long liveMemberId, Long liveRelationshipId) {
}
