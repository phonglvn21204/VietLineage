package com.company.project.module.moderation.model;

import com.company.project.module.moderation.enums.ReportProvenance;

import java.util.List;

public record ReportAssessment(ReportProvenance provenance, String policyVersion, List<ReportActorEvidence> actors) {
    public ReportAssessment {
        actors = actors == null ? List.of() : List.copyOf(actors);
    }

    public static ReportAssessment unknown() {
        return new ReportAssessment(ReportProvenance.UNKNOWN, null, List.of());
    }
}
