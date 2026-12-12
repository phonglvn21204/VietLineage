package com.company.project.module.moderation.service.impl;

import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.moderation.dto.request.ConcludeReportRequest;
import com.company.project.module.moderation.dto.request.ReportTargetRequest;
import com.company.project.module.moderation.dto.request.StartReportReviewRequest;
import com.company.project.module.moderation.entity.Report;
import com.company.project.module.moderation.entity.ReportContextActor;
import com.company.project.module.moderation.entity.ReportHistory;
import com.company.project.module.moderation.enums.ReportActorKind;
import com.company.project.module.moderation.enums.ReportHistoryEvent;
import com.company.project.module.moderation.enums.ReportOrigin;
import com.company.project.module.moderation.enums.ReportOutcome;
import com.company.project.module.moderation.enums.ReportProvenance;
import com.company.project.module.moderation.enums.ReportStatus;
import com.company.project.module.moderation.enums.ReportTargetType;
import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.mapper.ReportMapper;
import com.company.project.module.moderation.model.ReportActionEvidence;
import com.company.project.module.moderation.model.ReportActorEvidence;
import com.company.project.module.moderation.model.ReportAssessment;
import com.company.project.module.moderation.model.ReportScope;
import com.company.project.module.moderation.model.ReportTargetSnapshot;
import com.company.project.module.moderation.repository.ReportContextActorRepository;
import com.company.project.module.moderation.repository.ReportHistoryRepository;
import com.company.project.module.moderation.repository.ReportRepository;
import com.company.project.module.moderation.support.ReportPolicy;
import com.company.project.module.moderation.support.ReportQuotaAdmission;
import com.company.project.module.moderation.support.ReportQuotaLedger;
import com.company.project.module.moderation.support.ReportTargetAccess;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Policy evidence is treated as untrusted data; this unit class does not enable the production policy. */
class ReportEvidenceBoundaryTest {
    private final ReportRepository reports = mock(ReportRepository.class);
    private final ReportHistoryRepository histories = mock(ReportHistoryRepository.class);
    private final ReportContextActorRepository actors = mock(ReportContextActorRepository.class);
    private final AuditLogRepository audits = mock(AuditLogRepository.class);
    private final ReportTargetAccess access = mock(ReportTargetAccess.class);
    private final ReportPolicy policy = mock(ReportPolicy.class);
    private final EntityManager em = mock(EntityManager.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final ReportServiceImpl service = new ReportServiceImpl(reports, histories, actors, audits, access, policy,
            mock(ReportQuotaLedger.class), mock(ReportQuotaAdmission.class), new ReportMapper(), em, transactions);
    private final User reviewer = User.builder().id(2L).build();
    private final Clan clan = Clan.builder().id(10L).owner(reviewer).build();
    private Report report;
    private ReportTargetSnapshot target;
    private ReportAssessment assessment;

    @BeforeEach
    void setup() {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        report = Report.builder().id(20L).recordOrigin(ReportOrigin.MVP).reporter(User.builder().id(1L).build())
                .status(ReportStatus.REVIEWING).reviewerId(2L).description("Synthetic report content")
                .changedAt(Instant.now().minusSeconds(1)).openTargetType("FAMILY_MEMBER").openTargetId(30L).build();
        var scope = new ReportScope(20L, 1L, 10L, "FAMILY_MEMBER", 30L, 10L, 100L, null, null, 30L, null);
        target = target(6, List.of());
        assessment = new ReportAssessment(ReportProvenance.SUFFICIENT, "POLICY_V1", List.of());
        when(access.reviewerReader(2L, 10L)).thenReturn(clan);
        when(reports.managedScope(20L, 10L)).thenReturn(Optional.of(scope));
        when(access.current(2L, scope)).thenAnswer(call -> target);
        when(reports.lockId(20L, 10L)).thenReturn(Optional.of(20L));
        when(em.find(Report.class, 20L)).thenReturn(report);
        when(em.getReference(eq(User.class), anyLong())).thenAnswer(call -> User.builder().id(call.getArgument(1)).build());
        when(histories.findByReportIdOrderByIdAsc(20L)).thenReturn(List.of(ReportHistory.builder()
                .eventType(ReportHistoryEvent.REVIEW_STARTED).observedTargetVersion(5L).build()));
        when(policy.assess(any())).thenAnswer(call -> assessment);
        when(policy.supportsAction("TEST_ACTION")).thenReturn(true);
        when(audits.saveAndFlush(any())).thenAnswer(call -> {
            AuditLog row = call.getArgument(0);
            row.setId(200L);
            return row;
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"kind", "id", "clan", "target-type", "target", "actor-absent", "actor-zero", "reviewer", "before", "after", "no-change"})
    void anActionCannotResolveAReportUnlessItsTargetActorAndRevisionAreProven(String invalid) {
        long before = 5, after = invalid.equals("after") ? 7 : 6;
        if (invalid.equals("before")) {
            before = 4;
        }
        if (invalid.equals("no-change")) {
            target = target(5, List.of());
            after = 5;
        }
        Long actor = switch (invalid) {
            case "actor-absent" -> null;
            case "actor-zero" -> 0L;
            case "reviewer" -> 2L;
            default -> 3L;
        };
        var action = new ReportActionEvidence(invalid.equals("kind") ? "OTHER_ACTION" : "TEST_ACTION",
                invalid.equals("id") ? 99L : 50L, actor, invalid.equals("clan") ? 99L : 10L,
                invalid.equals("target-type") ? ReportTargetType.POST : ReportTargetType.FAMILY_MEMBER,
                invalid.equals("target") ? 99L : 30L, before, after);
        verifyAction(action);
        assertError("REPORT_ACTION_UNVERIFIABLE", () -> conclude());
        assertUnchanged();
    }

    @ParameterizedTest
    @ValueSource(strings = {"actor", "zero-actor", "kind", "source-kind", "source-id", "zero-source-id", "source-version",
            "negative-source-version", "policy", "bad-policy", "unbound-id", "unbound-version", "unbound-policy"})
    void malformedActorAttributionCannotBeRecordedAsEvidence(String invalid) {
        Long actor = invalid.equals("actor") ? null : invalid.equals("zero-actor") ? 0L : 3L;
        ReportActorKind kind = invalid.equals("kind") ? null : ReportActorKind.EDITOR;
        String sourceKind = invalid.startsWith("unbound-") ? null : invalid.equals("source-kind") ? "untrusted-kind" : "SYNTHETIC_TEST";
        Long id = invalid.equals("source-id") ? null : invalid.equals("zero-source-id") ? 0L : 50L;
        Long version = invalid.equals("source-version") ? null : invalid.equals("negative-source-version") ? -1L : 6L;
        String policyVersion = invalid.equals("policy") ? null : invalid.equals("bad-policy") ? "untrusted policy" : "POLICY_V1";
        if (invalid.startsWith("unbound-")) {
            id = invalid.equals("unbound-id") ? 50L : null;
            version = invalid.equals("unbound-version") ? 6L : null;
            policyVersion = invalid.equals("unbound-policy") ? "POLICY_V1" : null;
        }
        target = target(6, List.of(new ReportActorEvidence(actor, kind, sourceKind, id, version, policyVersion)));
        verifyAction(validAction());
        assertError("REPORT_POLICY_UNAVAILABLE", () -> conclude());
        assertUnchanged();
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "provenance", "missing-version", "bad-version"})
    void incompletePolicyAssessmentCannotBeTreatedAsSufficientProvenance(String invalid) {
        assessment = switch (invalid) {
            case "missing" -> null;
            case "provenance" -> new ReportAssessment(null, "POLICY_V1", List.of());
            case "missing-version" -> new ReportAssessment(ReportProvenance.SUFFICIENT, null, List.of());
            case "bad-version" -> new ReportAssessment(ReportProvenance.SUFFICIENT, "bad version", List.of());
            default -> throw new IllegalArgumentException(invalid);
        };
        assertError("REPORT_POLICY_UNAVAILABLE", () -> conclude());
        assertUnchanged();
    }

    @Test
    void unsupportedAndUnverifiedActionsCannotBecomeAConclusion() {
        when(policy.supportsAction("TEST_ACTION")).thenReturn(false);
        assertError("REPORT_UNSUPPORTED_ACTION", () -> conclude());
        when(policy.supportsAction("TEST_ACTION")).thenReturn(true);
        assertError("REPORT_ACTION_UNVERIFIABLE", () -> conclude());
        assertUnchanged();
    }

    @Test
    void duplicateAttributionRetainsItsFirstSourceAndSealsOneActorKindEntry() {
        var first = new ReportActorEvidence(3L, ReportActorKind.EDITOR, "SYNTHETIC_TEST", 50L, 6L, "POLICY_V1");
        var later = new ReportActorEvidence(3L, ReportActorKind.EDITOR, "SYNTHETIC_TEST", 51L, 6L, "POLICY_V1");
        target = target(6, List.of(first, later));
        verifyAction(validAction());
        conclude();
        assertThat(report.getStatus()).isEqualTo(ReportStatus.RESOLVED);
        assertThat(report.getOpenTargetId()).isNull();
        var context = ArgumentCaptor.forClass(ReportContextActor.class);
        verify(actors, times(3)).save(context.capture());
        assertThat(context.getAllValues()).filteredOn(row -> row.getActorKind() == ReportActorKind.EDITOR)
                .singleElement().satisfies(row -> assertThat(row.getSourceId()).isEqualTo(50L));
        var history = ArgumentCaptor.forClass(ReportHistory.class);
        verify(histories).saveAndFlush(history.capture());
        assertThat(history.getValue().isContextSealed()).isTrue();
        assertThat(history.getValue().getRemedialActorId()).isEqualTo(3L);
        verify(reports).flush();
    }

    @Test
    void unknownProvenanceDoesNotPreventAnExplicitUnsubstantiatedRejection() {
        target = target(5, List.of());
        assessment = ReportAssessment.unknown();
        service.conclude(2L, 10L, 20L, new ConcludeReportRequest(0, 5, ReportStatus.REJECTED,
                ReportOutcome.NOT_SUBSTANTIATED, "Synthetic review note", null));
        assertThat(report.getStatus()).isEqualTo(ReportStatus.REJECTED);
        assertThat(report.getOutcomeCode()).isEqualTo(ReportOutcome.NOT_SUBSTANTIATED);
        verify(reports).flush();
    }

    @ParameterizedTest
    @ValueSource(strings = {"negative-report", "negative-target", "report-version", "target-version", "overflow"})
    void reviewCommandsRequireExactNonnegativeVersionsWithRoomForAnotherRevision(String invalid) {
        report.setStatus(ReportStatus.PENDING);
        long version = invalid.equals("negative-report") ? -1 : invalid.equals("report-version") ? 1 : 0;
        long targetVersion = invalid.equals("negative-target") ? -1 : invalid.equals("target-version") ? 7 : 6;
        if (invalid.equals("overflow")) {
            report.setVersion(Long.MAX_VALUE);
            version = Long.MAX_VALUE;
        }
        var request = new StartReportReviewRequest(version, targetVersion);
        String code = invalid.startsWith("negative") ? "REPORT_INVALID_INPUT" : invalid.equals("report-version")
                ? "REPORT_VERSION_CONFLICT" : invalid.equals("target-version") ? "REPORT_TARGET_CHANGED" : "REPORT_STATE_CONFLICT";
        assertError(code, () -> service.start(2L, 10L, 20L, request));
        assertThat(report.getStatus()).isEqualTo(ReportStatus.PENDING);
        verify(reports, never()).flush();
    }

    private ReportTargetSnapshot target(long version, List<ReportActorEvidence> evidence) {
        return new ReportTargetSnapshot(ReportTargetType.FAMILY_MEMBER, 30L, 10L, 2L, true, 100L, null,
                version, new ReportTargetRequest(ReportTargetType.FAMILY_MEMBER, 100L, 30L, null, null), evidence);
    }

    private ReportActionEvidence validAction() {
        return new ReportActionEvidence("TEST_ACTION", 50L, 3L, 10L, ReportTargetType.FAMILY_MEMBER, 30L, 5, 6);
    }

    private void verifyAction(ReportActionEvidence action) {
        when(policy.verifyAction(any(), eq(5L), any())).thenReturn(Optional.of(action));
    }

    private void conclude() {
        service.conclude(2L, 10L, 20L, new ConcludeReportRequest(0, target.version(), ReportStatus.RESOLVED,
                ReportOutcome.ACTION_VERIFIED, "Synthetic review note", new ConcludeReportRequest.ActionReference("TEST_ACTION", 50)));
    }

    private void assertUnchanged() {
        assertThat(report.getStatus()).isEqualTo(ReportStatus.REVIEWING);
        assertThat(report.getOpenTargetId()).isEqualTo(30L);
        verify(reports, never()).flush();
        verify(histories, never()).saveAndFlush(any());
        verify(audits, never()).saveAndFlush(any());
    }

    private void assertError(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(ReportException.class)
                .satisfies(error -> assertThat(((ReportException) error).getErrorCode()).isEqualTo(code));
    }
}
