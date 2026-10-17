package com.company.project.module.moderation.model;

import com.company.project.module.moderation.enums.ReportTargetType;

public record ReportActionEvidence(String kind, Long id, Long actorId, Long clanId, ReportTargetType targetType,
        Long targetId, long beforeVersion, long afterVersion) {
}
