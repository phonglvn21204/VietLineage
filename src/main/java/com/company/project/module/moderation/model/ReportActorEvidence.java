package com.company.project.module.moderation.model;

import com.company.project.module.moderation.enums.ReportActorKind;

public record ReportActorEvidence(Long actorId, ReportActorKind kind, String sourceKind,
        Long sourceId, Long sourceVersion, String policyVersion) {
    public static ReportActorEvidence binding(Long actorId, ReportActorKind kind) {
        return new ReportActorEvidence(actorId, kind, null, null, null, null);
    }
}
