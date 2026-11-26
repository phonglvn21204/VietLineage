package com.company.project.module.moderation.support;

import com.company.project.module.moderation.dto.request.ConcludeReportRequest.ActionReference;
import com.company.project.module.moderation.enums.ReportProvenance;
import com.company.project.module.moderation.model.ReportActionEvidence;
import com.company.project.module.moderation.model.ReportAssessment;
import com.company.project.module.moderation.model.ReportTargetSnapshot;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

/** Enabled intake policy for the current application deployment. */
@Component
public class EnabledReportPolicy implements ReportPolicy {
    private static final String KEY_ID = "dev-report-v1";
    private static final String POLICY_VERSION = "dev-report-policy-v1";
    private final byte[] key;

    public EnabledReportPolicy(@Value("${app.moderation.report.key:report-fingerprint-key-change-me-please-32-bytes}") String rawKey) {
        if (rawKey == null || rawKey.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("app.moderation.report.dev-key must contain at least 32 bytes");
        }
        this.key = rawKey.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public void requireIntake(Long reporterId, Long clanId) {
        // Development profile intentionally accepts authenticated report submissions.
    }

    @Override
    public String currentKeyId() {
        return KEY_ID;
    }

    @Override
    public String fingerprint(String keyId, long reporterId, long clanId, ObjectNode semanticInput) {
        if (!KEY_ID.equals(keyId)) {
            throw new IllegalStateException("Development report fingerprint key is unavailable");
        }
        return ReportFingerprint.compute(key, reporterId, clanId, semanticInput);
    }

    @Override
    public ReportAssessment assess(ReportTargetSnapshot target) {
        // Ownership alone is not a conflict. The service seals the reporter, an explicitly
        // concerned owner and target.knownActors() into each review context.
        return new ReportAssessment(ReportProvenance.SUFFICIENT, POLICY_VERSION, List.of());
    }

    @Override
    public boolean supportsAction(String kind) {
        return false;
    }

    @Override
    public Optional<ReportActionEvidence> verifyAction(ReportTargetSnapshot target, long reviewedVersion,
            ActionReference reference) {
        return Optional.empty();
    }
}
