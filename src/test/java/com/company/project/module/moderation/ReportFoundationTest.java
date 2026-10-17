package com.company.project.module.moderation;

import com.company.project.module.moderation.entity.Report;
import com.company.project.module.moderation.enums.ReportOrigin;
import com.company.project.module.moderation.enums.ReportProvenance;
import com.company.project.module.moderation.support.ReportConstraintViolation;
import com.company.project.module.moderation.support.ReportFingerprint;
import com.company.project.module.moderation.support.ReportPages;
import com.company.project.module.moderation.support.ReportReviewEligibility;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReportFoundationTest {
    @Test
    void legacyBuilderDoesNotInventStatusScopeRequestOrTrust() {
        Report report = Report.builder().targetType("SYNTHETIC_UNKNOWN").targetId(1L).reason("legacy").build();
        assertThat(report.getRecordOrigin()).isEqualTo(ReportOrigin.LEGACY_UNTRUSTED);
        assertThat(report.getStatus()).isNull();
        assertThat(report.getVersion()).isZero();
        assertThat(report.getClanId()).isNull();
        assertThat(report.getSubmittedAt()).isNull();
        assertThat(report.getRequestId()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"-1,20", "0,0", "0,101", "1001,100", "2147483647,100"})
    void pageBoundsRejectOverflowAndUnboundedOffset(int page, int size) {
        assertThatThrownBy(() -> ReportPages.receipts(page, size)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void pageBoundAndStableTieBreakAreFixed() {
        assertThat(ReportPages.receipts(1000, 100).getOffset()).isEqualTo(100000);
        assertThat(ReportPages.receipts(0, 20).getSort().toString()).isEqualTo("submittedAt: DESC,id: DESC");
    }

    @Test
    void missingEvidenceAndChangedOwnerCannotCreateIndependence() {
        assertThat(ReportReviewEligibility.independent(3L, 3L, 2L, ReportProvenance.UNKNOWN, List.of())).isFalse();
        assertThat(ReportReviewEligibility.independent(3L, 4L, 2L, ReportProvenance.SUFFICIENT, List.of())).isFalse();
        assertThat(ReportReviewEligibility.independent(3L, 3L, 3L, ReportProvenance.SUFFICIENT, List.of())).isFalse();
        assertThat(ReportReviewEligibility.independent(3L, 3L, 2L, ReportProvenance.SUFFICIENT, List.of(3L))).isFalse();
        assertThat(ReportReviewEligibility.independent(3L, 3L, 2L, ReportProvenance.SUFFICIENT, Collections.nCopies(257, 5L))).isFalse();
        assertThat(ReportReviewEligibility.independent(3L, 3L, 2L, ReportProvenance.SUFFICIENT, List.of(0L))).isFalse();
    }

    @Test
    void knownContextRuleDoesNotAllowImplicitReviewerReassignment() {
        assertThat(ReportReviewEligibility.independent(3L, 3L, 2L, ReportProvenance.SUFFICIENT, List.of(5L))).isTrue();
        assertThat(ReportReviewEligibility.mayConclude(4L, 3L, 4L, 2L, ReportProvenance.SUFFICIENT, List.of(5L))).isFalse();
        assertThat(ReportReviewEligibility.mayConclude(3L, 3L, 3L, 2L, ReportProvenance.SUFFICIENT, List.of(5L))).isTrue();
    }

    @Test
    void fingerprintBindsPrincipalClanPayloadAndKeyButIgnoresObjectFieldOrder() throws Exception {
        ObjectMapper json = new ObjectMapper();
        var a = json.createObjectNode().put("description", "Synthetic report details").put("concernsOwner", false);
        a.set("target", json.createObjectNode().put("type", "POST").put("postSlug", "synthetic"));
        var b = json.createObjectNode();
        b.set("target", json.createObjectNode().put("postSlug", "synthetic").put("type", "POST"));
        b.put("concernsOwner", false).put("description", "Synthetic report details");
        byte[] key = "synthetic-report-test-key-not-installed-in-runtime".getBytes(StandardCharsets.UTF_8);
        String digest = ReportFingerprint.compute(key, 2, 1, a);
        assertThat(digest).matches("[a-f0-9]{64}").isEqualTo(ReportFingerprint.compute(key, 2, 1, b));
        assertThat(ReportFingerprint.compute(key, 3, 1, a)).isNotEqualTo(digest);
        assertThat(ReportFingerprint.compute(key, 2, 2, a)).isNotEqualTo(digest);
        b.put("concernsOwner", true);
        assertThat(ReportFingerprint.compute(key, 2, 1, b)).isNotEqualTo(digest);
        key[0]++;
        assertThat(ReportFingerprint.compute(key, 2, 1, a)).isNotEqualTo(digest);
        assertThatThrownBy(() -> ReportFingerprint.compute(null, 2, 1, a)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"uk_report_request", "uk_report_open"})
    void namedUniqueRequiresMatchingSqlState(String name) {
        assertThat(ReportConstraintViolation.recognizedName(constraint("23505", name))).isEqualTo(name);
        assertThat(ReportConstraintViolation.recognizedName(constraint("23514", name))).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"fk_report_live_website", "fk_report_live_post", "fk_report_live_tree", "fk_report_live_member", "fk_report_live_relationship"})
    void onlyKnownReferenceConstraintsAreConflicts(String name) {
        assertThat(ReportConstraintViolation.recognizedName(constraint("23503", name))).isEqualTo(name);
    }

    @ParameterizedTest
    @CsvSource({"23505,unrelated_unique", "23503,fk_report_history_audit", "23514,ct_report_lifecycle_history", "08006,uk_report_open"})
    void unrelatedErrorsAndMessageSubstringsAreNotFalseConflicts(String state, String name) {
        assertThat(ReportConstraintViolation.recognizedName(constraint(state, name))).isNull();
        assertThat(ReportConstraintViolation.recognizedName(new SQLException("uk_report_open fk_report_live_member", state))).isNull();
    }

    private Throwable constraint(String state, String name) {
        return new IllegalStateException(new ConstraintViolationException("Synthetic sanitized error", new SQLException("unused", state), name));
    }
}
