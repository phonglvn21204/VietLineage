package com.company.project.module.moderation.model;

import com.company.project.module.moderation.dto.request.ReportTargetRequest;
import com.company.project.module.moderation.enums.ReportTargetType;

import java.util.List;

public record ReportTargetSnapshot(ReportTargetType type, Long id, Long clanId, Long ownerId,
        boolean ownerActive, Long treeId, Long websiteId, long version, ReportTargetRequest selector,
        List<ReportActorEvidence> knownActors) {
    public ReportTargetSnapshot {
        knownActors = List.copyOf(knownActors);
    }
}
