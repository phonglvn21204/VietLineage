package com.company.project.module.moderation.support;

import com.company.project.module.moderation.dto.request.ConcludeReportRequest.ActionReference;
import com.company.project.module.moderation.model.ReportActionEvidence;
import com.company.project.module.moderation.model.ReportAssessment;
import com.company.project.module.moderation.model.ReportTargetSnapshot;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Optional;

/** No operational implementation is approved. Positive policies belong in test source only. */
public interface ReportPolicy {
    void requireIntake(Long reporterId, Long clanId);

    String currentKeyId();

    String fingerprint(String keyId, long reporterId, long clanId, ObjectNode semanticInput);

    ReportAssessment assess(ReportTargetSnapshot target);

    boolean supportsAction(String kind);

    Optional<ReportActionEvidence> verifyAction(ReportTargetSnapshot target, long reviewedVersion, ActionReference reference);
}
