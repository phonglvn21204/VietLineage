package com.company.project.module.moderation.support;

import com.company.project.module.moderation.dto.request.ConcludeReportRequest.ActionReference;
import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.model.ReportActionEvidence;
import com.company.project.module.moderation.model.ReportAssessment;
import com.company.project.module.moderation.model.ReportTargetSnapshot;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class UnapprovedReportPolicy implements ReportPolicy {
    @Override
    public void requireIntake(Long reporterId, Long clanId) {
        throw ReportException.unavailable();
    }

    @Override
    public String currentKeyId() {
        throw ReportException.unavailable();
    }

    @Override
    public String fingerprint(String keyId, long reporterId, long clanId, ObjectNode input) {
        throw ReportException.unavailable();
    }

    @Override
    public ReportAssessment assess(ReportTargetSnapshot target) {
        return ReportAssessment.unknown();
    }

    @Override
    public boolean supportsAction(String kind) {
        return false;
    }

    @Override
    public Optional<ReportActionEvidence> verifyAction(ReportTargetSnapshot target, long version, ActionReference reference) {
        return Optional.empty();
    }
}
