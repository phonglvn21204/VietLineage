package com.company.project.module.moderation.service.impl;

import com.company.project.common.exception.UnauthorizedException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.moderation.dto.request.ConcludeReportRequest;
import com.company.project.module.moderation.dto.request.CreateReportRequest;
import com.company.project.module.moderation.dto.request.ReportTargetRequest;
import com.company.project.module.moderation.dto.request.StartReportReviewRequest;
import com.company.project.module.moderation.dto.response.ReportDetailResponse;
import com.company.project.module.moderation.dto.response.ReportQueueResponse;
import com.company.project.module.moderation.dto.response.ReportReceiptResponse;
import com.company.project.module.moderation.dto.response.ReportSubmissionResponse;
import com.company.project.module.moderation.entity.Report;
import com.company.project.module.moderation.entity.ReportContextActor;
import com.company.project.module.moderation.entity.ReportHistory;
import com.company.project.module.moderation.enums.ReportActorKind;
import com.company.project.module.moderation.enums.ReportHistoryEvent;
import com.company.project.module.moderation.enums.ReportLifecycleSlot;
import com.company.project.module.moderation.enums.ReportOrigin;
import com.company.project.module.moderation.enums.ReportOutcome;
import com.company.project.module.moderation.enums.ReportProvenance;
import com.company.project.module.moderation.enums.ReportReviewAvailability;
import com.company.project.module.moderation.enums.ReportStatus;
import com.company.project.module.moderation.enums.ReportTargetType;
import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.mapper.ReportMapper;
import com.company.project.module.moderation.model.ReportAssessment;
import com.company.project.module.moderation.model.ReportPageEntry;
import com.company.project.module.moderation.model.ReportScope;
import com.company.project.module.moderation.model.ReportTargetSnapshot;
import com.company.project.module.moderation.repository.ReportContextActorRepository;
import com.company.project.module.moderation.repository.ReportHistoryRepository;
import com.company.project.module.moderation.repository.ReportRepository;
import com.company.project.module.moderation.support.ReportFingerprint;
import com.company.project.module.moderation.support.ReportPolicy;
import com.company.project.module.moderation.support.ReportQuotaAdmission;
import com.company.project.module.moderation.support.ReportQuotaLedger;
import com.company.project.module.moderation.support.ReportTargetAccess;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.persistence.EntityManager;
import org.hibernate.JDBCException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.sql.SQLException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Service decisions at repository/policy boundaries; these mocks do not prove native SQL or rollback. */
class ReportServiceDecisionBoundaryTest {
    private static final Instant SUBMITTED = Instant.parse("2026-12-01T00:00:00Z");
    private static final String DESCRIPTION = "Synthetic private report description";
    private static final String NOTE = "Synthetic private review conclusion";
    private static final String CURRENT_KEY = "current-key-v2";
    private static final String RETAINED_KEY = "retained-key-v1";
    private static final String DIGEST = "a".repeat(64);
    private final ReportRepository reports = mock(ReportRepository.class);
    private final ReportHistoryRepository histories = mock(ReportHistoryRepository.class);
    private final ReportContextActorRepository actors = mock(ReportContextActorRepository.class);
    private final AuditLogRepository audits = mock(AuditLogRepository.class);
    private final ReportTargetAccess access = mock(ReportTargetAccess.class);
    private final ReportPolicy policy = mock(ReportPolicy.class);
    private final ReportQuotaLedger ledger = mock(ReportQuotaLedger.class);
    private final ReportQuotaAdmission admission = mock(ReportQuotaAdmission.class);
    private final EntityManager em = mock(EntityManager.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final ReportServiceImpl service = new ReportServiceImpl(reports, histories, actors, audits,
            access, policy, ledger, admission, new ReportMapper(), em, transactions);
    private final User reporter = User.builder().id(1L).build();
    private final User reviewer = User.builder().id(2L).build();
    private final Clan clan = Clan.builder().id(10L).owner(reviewer).build();
    private final ReportTargetRequest selector = new ReportTargetRequest(ReportTargetType.FAMILY_MEMBER,
            100L, 30L, null, null);
    private final CreateReportRequest request = new CreateReportRequest(
            UUID.fromString("82ca7625-a4b4-418a-b2ed-f593017ee6e1"), selector, "PROFILE_INACCURACY", DESCRIPTION, false);
    private final ReportScope scope = new ReportScope(20L, 1L, 10L, "FAMILY_MEMBER", 30L,
            10L, 100L, null, null, 30L, null);
    private final ReportTargetSnapshot target = new ReportTargetSnapshot(ReportTargetType.FAMILY_MEMBER,
            30L, 10L, 2L, true, 100L, null, 5, selector, List.of());
    private final List<TransactionStatus> begun = new ArrayList<>();
    private List<ReportHistory> retainedHistory;
    private Report report;

    @BeforeEach
    void setup() {
        report = Report.builder().id(20L).reporter(reporter).recordOrigin(ReportOrigin.MVP)
                .clanId(10L).treeId(100L).liveClanId(10L).liveTreeId(100L).liveMemberId(30L)
                .targetType("FAMILY_MEMBER").targetId(30L).reason("PROFILE_INACCURACY").description(DESCRIPTION)
                .status(ReportStatus.PENDING).submittedAt(SUBMITTED).changedAt(SUBMITTED).concernsOwner(false)
                .requestId(request.requestId()).requestFingerprint(DIGEST).fingerprintVersion(ReportFingerprint.VERSION)
                .fingerprintKeyId(RETAINED_KEY).openTargetType("FAMILY_MEMBER").openTargetId(30L).build();
        retainedHistory = List.of(history(ReportHistoryEvent.SUBMITTED, 0, SUBMITTED));
        when(transactions.getTransaction(any())).thenAnswer(call -> {
            TransactionStatus status = new SimpleTransactionStatus();
            begun.add(status);
            return status;
        });
        when(access.caller(1L)).thenReturn(reporter);
        when(access.caller(2L)).thenReturn(reviewer);
        when(access.reviewerReader(2L, 10L)).thenReturn(clan);
        when(access.resolve(1L, 10L, selector)).thenReturn(target);
        when(access.current(anyLong(), eq(scope))).thenReturn(target);
        when(reports.ownScope(20L, 1L)).thenReturn(Optional.of(scope));
        when(reports.managedScope(20L, 10L)).thenReturn(Optional.of(scope));
        when(reports.lockId(20L, 10L)).thenReturn(Optional.of(20L));
        when(reports.findByReporterIdAndRequestIdAndRecordOrigin(1L, request.requestId(), ReportOrigin.MVP))
                .thenReturn(Optional.empty());
        when(em.find(Report.class, 20L)).thenReturn(report);
        when(em.getReference(eq(User.class), anyLong())).thenAnswer(call ->
                User.builder().id(call.getArgument(1)).build());
        when(histories.findByReportIdOrderByIdAsc(20L)).thenAnswer(call -> retainedHistory);
        when(policy.currentKeyId()).thenReturn(CURRENT_KEY);
        when(policy.fingerprint(anyString(), eq(1L), eq(10L), any(ObjectNode.class))).thenReturn(DIGEST);
        when(policy.assess(target)).thenReturn(new ReportAssessment(ReportProvenance.SUFFICIENT, "POLICY_V1", List.of()));
        when(admission.admitCase(eq(1L), eq(10L), any())).thenReturn(SUBMITTED);
        when(audits.saveAndFlush(any(AuditLog.class))).thenAnswer(call -> {
            AuditLog audit = call.getArgument(0);
            audit.setId(200L);
            return audit;
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"uk_report_request", "uk_report_open"})
    void recognizedUniqueRaceReplaysTheWinnerInANewTransactionAndProjectsCurrentVisibility(String constraint) {
        failCreate(constraint("23505", constraint));
        when(reports.findByReporterIdAndRequestIdAndRecordOrigin(1L, request.requestId(), ReportOrigin.MVP))
                .thenReturn(Optional.empty(), Optional.empty(), Optional.of(report));
        when(access.current(1L, scope)).thenReturn(null);
        ReportState before = state();

        ReportSubmissionResponse result = service.submit(1L, 10L, request);

        assertThat(result.created()).isFalse();
        assertThat(result.receipt()).isEqualTo(new ReportReceiptResponse(20L, 0, ReportStatus.PENDING,
                SUBMITTED, SUBMITTED, ReportReviewAvailability.TARGET_UNAVAILABLE, null));
        assertThat(state()).isEqualTo(before);
        assertThat(begun).hasSize(3).doesNotHaveDuplicates();
        InOrder sequence = inOrder(transactions, access, reports);
        sequence.verify(transactions).rollback(begun.get(0));
        sequence.verify(transactions).getTransaction(any());
        sequence.verify(access).caller(1L);
        sequence.verify(reports).findByReporterIdAndRequestIdAndRecordOrigin(1L, request.requestId(), ReportOrigin.MVP);
        sequence.verify(transactions).commit(begun.get(1));
        sequence.verify(transactions).getTransaction(any());
        sequence.verify(access).caller(1L);
        sequence.verify(access).current(1L, scope);
        sequence.verify(transactions).commit(begun.get(2));
        verify(policy).fingerprint(RETAINED_KEY, 1L, 10L, request.semanticInput());
        verify(policy).requireIntake(1L, 10L);
        assertFailedCreateDidNotAppend();
    }

    @ParameterizedTest
    @ValueSource(strings = {"uk_report_request", "uk_report_open"})
    void recognizedUniqueRaceWithoutTheSameRequestCannotInventAReplay(String constraint) {
        failCreate(constraint("23505", constraint));

        assertError("REPORT_ALREADY_OPEN", HttpStatus.CONFLICT, () -> service.submit(1L, 10L, request));

        verify(reports, times(3)).findByReporterIdAndRequestIdAndRecordOrigin(1L, request.requestId(), ReportOrigin.MVP);
        verify(access, times(2)).caller(1L);
        verify(reports, never()).ownScope(anyLong(), anyLong());
        verify(em, never()).find(eq(Report.class), anyLong());
        assertThat(begun).hasSize(2);
        verify(transactions).rollback(begun.get(0));
        verify(transactions).rollback(begun.get(1));
        assertFailedCreateDidNotAppend();
    }

    @Test
    void aPrincipalRevokedAfterUniqueFailureCannotReplayOrReceiveTheWinningReceipt() {
        failCreate(constraint("23505", "uk_report_request"));
        UnauthorizedException revoked = new UnauthorizedException("Active user required");
        when(access.caller(1L)).thenReturn(reporter).thenThrow(revoked);

        assertThatThrownBy(() -> service.submit(1L, 10L, request)).isSameAs(revoked);

        verify(reports, times(2)).findByReporterIdAndRequestIdAndRecordOrigin(1L, request.requestId(), ReportOrigin.MVP);
        verify(reports, never()).ownScope(anyLong(), anyLong());
        assertThat(begun).hasSize(2);
        verify(transactions).rollback(begun.get(1));
        assertFailedCreateDidNotAppend();
    }

    @Test
    void aUniqueRaceStillRejectsAWinningRequestBoundToDifferentContent() {
        failCreate(constraint("23505", "uk_report_request"));
        report.setRequestFingerprint("b".repeat(64));
        when(reports.findByReporterIdAndRequestIdAndRecordOrigin(1L, request.requestId(), ReportOrigin.MVP))
                .thenReturn(Optional.empty(), Optional.empty(), Optional.of(report));
        ReportState before = state();

        assertError("REPORT_REQUEST_REUSED", HttpStatus.CONFLICT, () -> service.submit(1L, 10L, request));

        assertThat(state()).isEqualTo(before);
        verify(policy).fingerprint(RETAINED_KEY, 1L, 10L, request.semanticInput());
        verify(reports, never()).ownScope(anyLong(), anyLong());
        assertFailedCreateDidNotAppend();
    }

    @ParameterizedTest
    @ValueSource(strings = {"fk_report_live_website", "fk_report_live_post", "fk_report_live_tree",
            "fk_report_live_member", "fk_report_live_relationship"})
    void aLostLiveReferenceIsUnavailableWithoutRetryingTheWriteOrAccounting(String constraint) {
        ReportTargetType type = switch (constraint) {
            case "fk_report_live_website" -> ReportTargetType.CLAN_WEBSITE;
            case "fk_report_live_post" -> ReportTargetType.POST;
            case "fk_report_live_relationship" -> ReportTargetType.FAMILY_RELATIONSHIP;
            default -> ReportTargetType.FAMILY_MEMBER;
        };
        boolean genealogy = type == ReportTargetType.FAMILY_MEMBER || type == ReportTargetType.FAMILY_RELATIONSHIP;
        ReportTargetRequest lostSelector = new ReportTargetRequest(type, genealogy ? 100L : null,
                type == ReportTargetType.FAMILY_MEMBER ? 30L : null,
                type == ReportTargetType.FAMILY_RELATIONSHIP ? 30L : null,
                type == ReportTargetType.POST ? "synthetic-post" : null);
        ReportTargetSnapshot lostTarget = new ReportTargetSnapshot(type, 30L, 10L, 2L, true,
                genealogy ? 100L : null, genealogy ? null : type == ReportTargetType.POST ? 200L : 30L,
                5, lostSelector, List.of());
        CreateReportRequest attemptedRequest = new CreateReportRequest(request.requestId(), lostSelector,
                "OTHER", DESCRIPTION, false);
        when(access.resolve(1L, 10L, lostSelector)).thenReturn(lostTarget);
        when(policy.assess(lostTarget)).thenReturn(new ReportAssessment(ReportProvenance.SUFFICIENT, "POLICY_V1", List.of()));
        failCreate(constraint("23503", constraint));

        assertError("REPORT_TARGET_UNAVAILABLE", HttpStatus.CONFLICT, () -> service.submit(1L, 10L, attemptedRequest));

        assertThat(begun).hasSize(1);
        verify(transactions).rollback(begun.get(0));
        verify(reports, times(2)).findByReporterIdAndRequestIdAndRecordOrigin(1L, request.requestId(), ReportOrigin.MVP);
        verify(reports, never()).ownScope(anyLong(), anyLong());
        Report attempted = assertFailedCreateDidNotAppend();
        assertThat(attempted.getTargetType()).isEqualTo(type.name());
        Long liveReference = switch (constraint) {
            case "fk_report_live_website" -> attempted.getLiveWebsiteId();
            case "fk_report_live_post" -> attempted.getLivePostId();
            case "fk_report_live_tree" -> attempted.getLiveTreeId();
            case "fk_report_live_relationship" -> attempted.getLiveRelationshipId();
            default -> attempted.getLiveMemberId();
        };
        assertThat(liveReference).isEqualTo("fk_report_live_tree".equals(constraint) ? 100L : 30L);
    }

    @ParameterizedTest
    @CsvSource({"23505,unrelated_unique", "23503,fk_report_history_audit", "23514,uk_report_open",
            "40001,uk_report_request", "08006,uk_report_open"})
    void anUnrecognizedDatabaseFailureIsPropagatedWithoutRecoveryOrWriteRetry(String sqlState, String constraint) {
        RuntimeException failure = constraint(sqlState, constraint);
        failCreate(failure);

        assertThatThrownBy(() -> service.submit(1L, 10L, request)).isSameAs(failure);

        assertThat(begun).hasSize(1);
        verify(transactions).rollback(begun.get(0));
        verify(access).caller(1L);
        verify(reports, times(2)).findByReporterIdAndRequestIdAndRecordOrigin(1L, request.requestId(), ReportOrigin.MVP);
        verify(reports, never()).ownScope(anyLong(), anyLong());
        assertFailedCreateDidNotAppend();
    }

    @Test
    void replayDiscoveredAfterTargetResolutionSkipsNewIntakeAndAllCaseWrites() {
        when(reports.findByReporterIdAndRequestIdAndRecordOrigin(1L, request.requestId(), ReportOrigin.MVP))
                .thenReturn(Optional.empty(), Optional.of(report));
        ReportState before = state();

        ReportSubmissionResponse result = service.submit(1L, 10L, request);

        assertThat(result.created()).isFalse();
        assertThat(result.receipt()).isEqualTo(new ReportReceiptResponse(20L, 0, ReportStatus.PENDING,
                SUBMITTED, SUBMITTED, ReportReviewAvailability.AVAILABLE, null));
        assertThat(state()).isEqualTo(before);
        InOrder sequence = inOrder(reports, access, policy);
        sequence.verify(reports).findByReporterIdAndRequestIdAndRecordOrigin(1L, request.requestId(), ReportOrigin.MVP);
        sequence.verify(access).resolve(1L, 10L, selector);
        sequence.verify(reports).findByReporterIdAndRequestIdAndRecordOrigin(1L, request.requestId(), ReportOrigin.MVP);
        sequence.verify(policy).fingerprint(RETAINED_KEY, 1L, 10L, request.semanticInput());
        verify(policy, never()).requireIntake(anyLong(), anyLong());
        verify(policy, never()).currentKeyId();
        verify(reports, never()).existsByReporterIdAndOpenTargetTypeAndOpenTargetIdAndRecordOrigin(anyLong(), anyString(), anyLong(), any());
        assertNoWritesOrAccounting();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "key with whitespace", "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789abc"})
    void invalidCurrentFingerprintKeyStopsBeforeDigestAdmissionOrPersistence(String invalidKey) {
        when(policy.currentKeyId()).thenReturn(invalidKey);

        assertError("REPORT_POLICY_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE, () -> service.submit(1L, 10L, request));

        verify(access).caller(1L);
        verify(access).resolve(1L, 10L, selector);
        verify(policy).requireIntake(1L, 10L);
        verify(policy, never()).fingerprint(any(), anyLong(), anyLong(), any());
        verify(policy, never()).assess(any());
        assertNoWritesOrAccounting();
    }

    @ParameterizedTest
    @MethodSource("invalidDigests")
    void invalidPolicyDigestCannotCreateOrReplayAReport(String route, String invalidDigest) {
        boolean replay = "replay".equals(route);
        if (replay) {
            when(reports.findByReporterIdAndRequestIdAndRecordOrigin(1L, request.requestId(), ReportOrigin.MVP))
                    .thenReturn(Optional.of(report));
        }
        String key = replay ? RETAINED_KEY : CURRENT_KEY;
        when(policy.fingerprint(eq(key), eq(1L), eq(10L), any(ObjectNode.class))).thenReturn(invalidDigest);
        ReportState before = state();

        assertError("REPORT_POLICY_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE, () -> service.submit(1L, 10L, request));

        verify(policy).fingerprint(key, 1L, 10L, request.semanticInput());
        if (replay) {
            assertThat(state()).isEqualTo(before);
            verify(access, never()).resolve(anyLong(), anyLong(), any());
            verify(policy, never()).requireIntake(anyLong(), anyLong());
        } else {
            verify(access).resolve(1L, 10L, selector);
            verify(policy).requireIntake(1L, 10L);
        }
        verify(reports, never()).ownScope(anyLong(), anyLong());
        assertNoWritesOrAccounting();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {2})
    void unsupportedStoredFingerprintVersionCannotBeReinterpretedUnderTheCurrentPolicy(Integer version) {
        // A repository compatibility fault must fail closed, never silently upgrade the stored binding.
        report.setFingerprintVersion(version);
        when(reports.findByReporterIdAndRequestIdAndRecordOrigin(1L, request.requestId(), ReportOrigin.MVP))
                .thenReturn(Optional.of(report));
        ReportState before = state();

        assertError("REPORT_POLICY_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE, () -> service.submit(1L, 10L, request));

        assertThat(state()).isEqualTo(before);
        verify(access).caller(1L);
        verify(access, never()).resolve(anyLong(), anyLong(), any());
        verifyNoInteractions(policy);
        assertNoWritesOrAccounting();
    }

    @ParameterizedTest
    @ValueSource(strings = {"reporter", "reviewer"})
    void scrubbedContentStaysHiddenFromBothReadersEvenWhenTheLiveTargetRemainsReadable(String reader) {
        scrub();
        ReportState before = state();

        ReportDetailResponse result = "reporter".equals(reader)
                ? service.ownDetail(1L, 20L) : service.detail(2L, 10L, 20L);

        assertThat(result.receipt()).isEqualTo(new ReportReceiptResponse(20L, 1, ReportStatus.PENDING,
                SUBMITTED, SUBMITTED.plusSeconds(30), ReportReviewAvailability.TARGET_UNAVAILABLE, null));
        assertThat(result.submittedContent()).isNull();
        assertThat(result.review()).isNull();
        assertThat(state()).isEqualTo(before);
        verify(access).current("reporter".equals(reader) ? 1L : 2L, scope);
        verify(em).refresh(report);
        assertNoWritesOrAccounting();
    }

    @ParameterizedTest
    @ValueSource(strings = {"scrubbed", "removed"})
    void managedQueueRedactsUnavailableTargetAndReasonWhileRetainingSelectionMetadata(String unavailable) {
        ReportPageEntry selected = new ReportPageEntry(20L, 0, ReportStatus.PENDING, SUBMITTED, SUBMITTED, null);
        if ("scrubbed".equals(unavailable)) {
            scrub();
        } else {
            when(access.current(2L, scope)).thenReturn(null);
        }
        when(reports.managedPage(eq(10L), eq(ReportStatus.PENDING), any(Pageable.class)))
                .thenAnswer(call -> new PageImpl<>(List.of(selected), call.getArgument(2), 1));
        ReportState before = state();

        PageResponse<ReportQueueResponse> result = service.queue(2L, 10L, 0, 20, ReportStatus.PENDING);

        assertThat(result.getTotalElements()).isEqualTo(1);
        assertThat(result.getContent()).containsExactly(new ReportQueueResponse(new ReportReceiptResponse(20L, 0,
                ReportStatus.PENDING, SUBMITTED, SUBMITTED, ReportReviewAvailability.TARGET_UNAVAILABLE, null), false, null, null));
        assertThat(state()).isEqualTo(before);
        verify(access, times(2)).caller(2L);
        verify(access, times(2)).reviewerReader(2L, 10L);
        verify(access).current(2L, scope);
        assertNoWritesOrAccounting();
    }

    @ParameterizedTest
    @ValueSource(strings = {"history", "start", "conclude"})
    void scrubbedReportCannotExposeHistoryOrBeReviewedDespiteMatchingTargetAccess(String operation) {
        if ("conclude".equals(operation)) {
            reviewing(SUBMITTED.plusSeconds(10));
        }
        scrub();
        ReportState before = state();
        Runnable command = switch (operation) {
            case "history" -> () -> service.history(2L, 10L, 20L);
            case "start" -> () -> service.start(2L, 10L, 20L, new StartReportReviewRequest(report.getVersion(), 5));
            default -> () -> service.conclude(2L, 10L, 20L, rejection());
        };

        assertError("history".equals(operation) ? "RESOURCE_NOT_FOUND" : "REPORT_TARGET_UNAVAILABLE",
                "history".equals(operation) ? HttpStatus.NOT_FOUND : HttpStatus.CONFLICT, command);

        assertThat(state()).isEqualTo(before);
        verify(access).current(2L, scope);
        verify(policy, never()).supportsAction(any());
        verify(policy, never()).verifyAction(any(), anyLong(), any());
        assertNoWritesOrAccounting();
    }

    @Test
    void reviewerRevocationBetweenPageSelectionAndHydrationPreventsQueuedContentFromEscaping() {
        ReportException revoked = ReportException.forbidden();
        when(access.reviewerReader(2L, 10L)).thenReturn(clan).thenThrow(revoked);
        when(reports.managedPage(eq(10L), eq(ReportStatus.PENDING), any(Pageable.class)))
                .thenAnswer(call -> new PageImpl<>(List.of(new ReportPageEntry(20L, 0, ReportStatus.PENDING,
                        SUBMITTED, SUBMITTED, null)), call.getArgument(2), 1));

        assertThatThrownBy(() -> service.queue(2L, 10L, 0, 20, ReportStatus.PENDING)).isSameAs(revoked);

        verify(access, times(2)).reviewerReader(2L, 10L);
        verify(reports, never()).managedScope(anyLong(), anyLong());
        verify(access, never()).current(anyLong(), any());
        verify(em, never()).find(eq(Report.class), anyLong());
        assertThat(begun).hasSize(2);
        verify(transactions).commit(begun.get(0));
        verify(transactions).rollback(begun.get(1));
        assertNoWritesOrAccounting();
    }

    @Test
    void incompleteReviewHistoryCannotAuthorizeAConclusionOrRepairTheStoredReport() {
        reviewing(SUBMITTED.plusSeconds(10));
        // Inject a repository consistency fault; native lifecycle constraints are not being relaxed or proved here.
        retainedHistory = List.of(retainedHistory.get(0));
        ReportState before = state();

        assertError("REPORT_STATE_CONFLICT", HttpStatus.CONFLICT,
                () -> service.conclude(2L, 10L, 20L, rejection()));

        assertThat(state()).isEqualTo(before);
        verify(access, times(2)).reviewerReader(2L, 10L);
        verify(policy, never()).supportsAction(any());
        verify(policy, never()).verifyAction(any(), anyLong(), any());
        assertNoWritesOrAccounting();
    }

    @ParameterizedTest
    @ValueSource(strings = {"start", "conclude"})
    void reviewLifecycleTimeNeverMovesBackwardsWhenStoredStateIsAheadOfTheClock(String operation) {
        Instant persistedTime = Instant.now().plusSeconds(86400).truncatedTo(ChronoUnit.MICROS);
        report.setSubmittedAt(persistedTime.minusSeconds(10));
        report.setChangedAt(persistedTime);
        if ("conclude".equals(operation)) {
            reviewing(persistedTime);
        } else {
            report.setSubmittedAt(persistedTime);
            retainedHistory = List.of(history(ReportHistoryEvent.SUBMITTED, 0, persistedTime));
        }
        List<HistoryState> previousHistory = state().history();
        long previousVersion = report.getVersion();
        // Model the revision supplied by repository flush; this does not establish a native optimistic-lock guarantee.
        doAnswer(call -> {
            report.setVersion(report.getVersion() + 1);
            return null;
        }).when(reports).flush();

        ReportReceiptResponse receipt = "start".equals(operation)
                ? service.start(2L, 10L, 20L, new StartReportReviewRequest(previousVersion, 5))
                : service.conclude(2L, 10L, 20L, rejection());

        assertThat(receipt.updatedAt()).isEqualTo(persistedTime);
        assertThat(receipt.version()).isEqualTo(previousVersion + 1);
        assertThat(report.getChangedAt()).isEqualTo(persistedTime);
        assertThat(report.getReviewerId()).isEqualTo(2L);
        assertThat(report.getReviewStartedAt()).isEqualTo(persistedTime);
        assertThat(report.getDescription()).isEqualTo(DESCRIPTION);
        assertThat(report.getRequestFingerprint()).isEqualTo(DIGEST);
        assertThat(report.getTargetId()).isEqualTo(30L);
        assertThat(state().history()).isEqualTo(previousHistory);
        ArgumentCaptor<ReportHistory> written = ArgumentCaptor.forClass(ReportHistory.class);
        verify(histories).saveAndFlush(written.capture());
        ReportHistory event = written.getValue();
        assertThat(event.getOccurredAt()).isEqualTo(persistedTime);
        assertThat(event.getReportVersion()).isEqualTo(previousVersion + 1);
        assertThat(event.getObservedTargetVersion()).isEqualTo(5L);
        assertThat(event.getActor().getId()).isEqualTo(2L);
        assertThat(event.getOwnerId()).isEqualTo(2L);
        assertThat(event.isContextSealed()).isTrue();
        if ("start".equals(operation)) {
            assertThat(receipt.status()).isEqualTo(ReportStatus.REVIEWING);
            assertThat(report.getOpenTargetId()).isEqualTo(30L);
            assertThat(event.getEventType()).isEqualTo(ReportHistoryEvent.REVIEW_STARTED);
            assertThat(event.getLifecycleSlot()).isEqualTo(ReportLifecycleSlot.START);
            assertThat(event.getNote()).isNull();
        } else {
            assertThat(receipt.status()).isEqualTo(ReportStatus.REJECTED);
            assertThat(receipt.outcomeCode()).isEqualTo(ReportOutcome.NOT_SUBSTANTIATED);
            assertThat(report.getOpenTargetId()).isNull();
            assertThat(report.getOpenTargetType()).isNull();
            assertThat(event.getEventType()).isEqualTo(ReportHistoryEvent.CONCLUDED);
            assertThat(event.getLifecycleSlot()).isEqualTo(ReportLifecycleSlot.CONCLUDE);
            assertThat(event.getReviewedTargetVersion()).isEqualTo(5L);
            assertThat(event.getCurrentTargetVersion()).isEqualTo(5L);
            assertThat(event.getNote()).isEqualTo(NOTE);
        }
        ArgumentCaptor<AuditLog> audit = ArgumentCaptor.forClass(AuditLog.class);
        verify(audits).saveAndFlush(audit.capture());
        assertThat(audit.getValue().getDetails()).isEqualTo("{\"version\":" + (previousVersion + 1) + "}")
                .doesNotContain(DESCRIPTION, NOTE);
        assertThat(audit.getValue().getEntityId()).isEqualTo(20L);
        ArgumentCaptor<ReportContextActor> context = ArgumentCaptor.forClass(ReportContextActor.class);
        verify(actors).save(context.capture());
        assertThat(context.getValue().getActor().getId()).isEqualTo(1L);
        assertThat(context.getValue().getActorKind()).isEqualTo(ReportActorKind.REPORTER);
        assertThat(context.getValue().getSourceKind()).isNull();
        verify(reports).flush();
        verify(reports, never()).saveAndFlush(any());
        verifyNoInteractions(ledger, admission);
        assertNoTargetWrites();
    }

    @ParameterizedTest
    @ValueSource(strings = {"own", "managed"})
    void hibernateSerializationFailureRetriesOnlyMetadataWithFreshRepeatableReadAndAuthorization(String route) {
        JDBCException serialization = jdbc("40001");
        if ("own".equals(route)) {
            when(reports.ownPage(eq(1L), eq(ReportStatus.PENDING), any(Pageable.class)))
                    .thenThrow(serialization).thenReturn(Page.empty());
        } else {
            when(reports.managedPage(eq(10L), eq(ReportStatus.PENDING), any(Pageable.class)))
                    .thenThrow(serialization).thenReturn(Page.empty());
        }

        PageResponse<?> result = "own".equals(route)
                ? service.ownList(1L, 0, 20, ReportStatus.PENDING)
                : service.queue(2L, 10L, 0, 20, ReportStatus.PENDING);

        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
        assertThat(begun).hasSize(2).doesNotHaveDuplicates();
        verify(transactions).rollback(begun.get(0));
        verify(transactions).commit(begun.get(1));
        if ("own".equals(route)) {
            verify(access, times(2)).caller(1L);
            verify(reports, times(2)).ownPage(eq(1L), eq(ReportStatus.PENDING), any(Pageable.class));
        } else {
            verify(access, times(2)).caller(2L);
            verify(access, times(2)).reviewerReader(2L, 10L);
            verify(reports, times(2)).managedPage(eq(10L), eq(ReportStatus.PENDING), any(Pageable.class));
        }
        assertReadIsolationAndNoHydration();
        assertNoWritesOrAccounting();
    }

    @ParameterizedTest
    @ValueSource(strings = {"authorization", "integrity"})
    void aDifferentFailureOnTheSecondMetadataReadIsPreservedAndNeverRetriedAgain(String secondFailure) {
        RuntimeException second = "authorization".equals(secondFailure)
                ? new UnauthorizedException("Active user required") : jdbc("23514");
        when(reports.ownPage(eq(1L), eq(ReportStatus.PENDING), any(Pageable.class)))
                .thenThrow(jdbc("40001")).thenThrow(second);
        if ("authorization".equals(secondFailure)) {
            when(access.caller(1L)).thenReturn(reporter).thenThrow(second);
        }

        assertThatThrownBy(() -> service.ownList(1L, 0, 20, ReportStatus.PENDING)).isSameAs(second);

        verify(access, times(2)).caller(1L);
        verify(reports, times("authorization".equals(secondFailure) ? 1 : 2))
                .ownPage(eq(1L), eq(ReportStatus.PENDING), any(Pageable.class));
        assertThat(begun).hasSize(2);
        verify(transactions).rollback(begun.get(0));
        verify(transactions).rollback(begun.get(1));
        assertReadIsolationAndNoHydration();
        assertNoWritesOrAccounting();
    }

    @Test
    void repeatedHibernateSerializationFailureStopsAfterTwoReadsWithSanitizedStoreError() {
        when(reports.ownPage(eq(1L), eq(ReportStatus.PENDING), any(Pageable.class))).thenThrow(jdbc("40001"));

        assertError("REPORT_STORE_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE,
                () -> service.ownList(1L, 0, 20, ReportStatus.PENDING));

        verify(reports, times(2)).ownPage(eq(1L), eq(ReportStatus.PENDING), any(Pageable.class));
        verify(access, times(2)).caller(1L);
        assertThat(begun).hasSize(2);
        verify(transactions).rollback(begun.get(0));
        verify(transactions).rollback(begun.get(1));
        assertReadIsolationAndNoHydration();
        assertNoWritesOrAccounting();
    }

    @Test
    void aHibernateConnectionFailureOnTheFirstPageReadIsNotTreatedAsSerialization() {
        JDBCException failure = jdbc("08006");
        when(reports.ownPage(eq(1L), eq(ReportStatus.PENDING), any(Pageable.class))).thenThrow(failure);

        assertThatThrownBy(() -> service.ownList(1L, 0, 20, ReportStatus.PENDING)).isSameAs(failure);

        verify(reports).ownPage(eq(1L), eq(ReportStatus.PENDING), any(Pageable.class));
        verify(access).caller(1L);
        assertThat(begun).hasSize(1);
        verify(transactions).rollback(begun.get(0));
        assertReadIsolationAndNoHydration();
        assertNoWritesOrAccounting();
    }

    private static Stream<Arguments> invalidDigests() {
        return Stream.of("create", "replay").flatMap(route -> Stream.of(
                Arguments.of(route, null), Arguments.of(route, "a".repeat(63)), Arguments.of(route, "A".repeat(64))));
    }

    private void failCreate(RuntimeException failure) {
        when(reports.saveAndFlush(any(Report.class))).thenThrow(failure);
    }

    private RuntimeException constraint(String sqlState, String name) {
        return new IllegalStateException("Synthetic persistence failure",
                new ConstraintViolationException("Synthetic constraint failure", new SQLException("Synthetic SQL", sqlState), name));
    }

    private JDBCException jdbc(String sqlState) {
        return new JDBCException("Synthetic metadata failure", new SQLException("Synthetic private SQL", sqlState));
    }

    private void reviewing(Instant startedAt) {
        report.setVersion(1);
        report.setStatus(ReportStatus.REVIEWING);
        report.setReviewerId(2L);
        report.setReviewStartedAt(startedAt);
        report.setChangedAt(startedAt);
        retainedHistory = List.of(history(ReportHistoryEvent.SUBMITTED, 0, report.getSubmittedAt()),
                history(ReportHistoryEvent.REVIEW_STARTED, 1, startedAt));
    }

    private void scrub() {
        report.setVersion(report.getVersion() + 1);
        report.setDescription(null);
        report.setDescriptionScrubbedAt(SUBMITTED.plusSeconds(30));
        report.setChangedAt(SUBMITTED.plusSeconds(30));
        List<ReportHistory> rows = new ArrayList<>(retainedHistory);
        rows.add(history(ReportHistoryEvent.CONTENT_SCRUBBED, report.getVersion(), report.getChangedAt()));
        retainedHistory = List.copyOf(rows);
    }

    private ReportHistory history(ReportHistoryEvent event, long version, Instant occurredAt) {
        ReportLifecycleSlot slot = switch (event) {
            case SUBMITTED -> ReportLifecycleSlot.SUBMIT;
            case REVIEW_STARTED -> ReportLifecycleSlot.START;
            default -> null;
        };
        return ReportHistory.builder().id(40L + version).report(report).reportVersion(version).eventType(event)
                .actor(event == ReportHistoryEvent.SUBMITTED ? reporter : reviewer).occurredAt(occurredAt)
                .lifecycleSlot(slot).fromStatus(event == ReportHistoryEvent.SUBMITTED ? null
                        : event == ReportHistoryEvent.REVIEW_STARTED ? ReportStatus.PENDING : report.getStatus())
                .toStatus(event == ReportHistoryEvent.SUBMITTED ? ReportStatus.PENDING : report.getStatus())
                .observedTargetVersion(5L).ownerId(2L).contextSealed(true).build();
    }

    private ConcludeReportRequest rejection() {
        return new ConcludeReportRequest(report.getVersion(), 5, ReportStatus.REJECTED,
                ReportOutcome.NOT_SUBSTANTIATED, NOTE, null);
    }

    private Report assertFailedCreateDidNotAppend() {
        ArgumentCaptor<Report> attempted = ArgumentCaptor.forClass(Report.class);
        verify(reports).saveAndFlush(attempted.capture());
        assertThat(attempted.getValue().getReporter().getId()).isEqualTo(1L);
        assertThat(attempted.getValue().getClanId()).isEqualTo(10L);
        assertThat(attempted.getValue().getTargetId()).isEqualTo(30L);
        assertThat(attempted.getValue().getRequestId()).isEqualTo(request.requestId());
        assertThat(attempted.getValue().getDescription()).isEqualTo(DESCRIPTION);
        verify(admission).admitCase(eq(1L), eq(10L), any());
        verifyNoInteractions(ledger, actors, audits);
        verify(histories, never()).saveAndFlush(any());
        verify(histories, never()).flush();
        verify(reports, never()).flush();
        assertNoTargetWrites();
        return attempted.getValue();
    }

    private void assertNoWritesOrAccounting() {
        verify(reports, never()).saveAndFlush(any());
        verify(reports, never()).flush();
        verify(histories, never()).saveAndFlush(any());
        verify(histories, never()).flush();
        verifyNoInteractions(actors, audits, ledger, admission);
        assertNoTargetWrites();
    }

    private void assertNoTargetWrites() {
        verify(em, never()).persist(any());
        verify(em, never()).merge(any());
        verify(em, never()).remove(any());
    }

    private void assertReadIsolationAndNoHydration() {
        ArgumentCaptor<TransactionDefinition> definitions = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactions, times(begun.size())).getTransaction(definitions.capture());
        assertThat(definitions.getAllValues()).allSatisfy(definition -> {
            assertThat(definition.getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            assertThat(definition.getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        });
        verify(reports, never()).ownScope(anyLong(), anyLong());
        verify(reports, never()).managedScope(anyLong(), anyLong());
        verify(access, never()).current(anyLong(), any());
        verifyNoInteractions(em);
    }

    private void assertError(String code, HttpStatus status, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(ReportException.class).satisfies(failure -> {
            ReportException error = (ReportException) failure;
            assertThat(error.getErrorCode()).isEqualTo(code);
            assertThat(error.getHttpStatus()).isEqualTo(status);
            assertThat(error.getMessage()).doesNotContain(DESCRIPTION, NOTE, "Synthetic private SQL");
        });
    }

    private ReportState state() {
        List<HistoryState> history = retainedHistory.stream().map(row -> new HistoryState(row.getId(), row.getEventType(),
                row.getReportVersion(), row.getActor().getId(), row.getOccurredAt(), row.getToStatus(),
                row.getObservedTargetVersion(), row.isContextSealed(), row.getNote())).toList();
        return new ReportState(report.getVersion(), report.getStatus(), report.getDescription(), report.getDescriptionScrubbedAt(),
                report.getChangedAt(), report.getReviewerId(), report.getReviewStartedAt(), report.getOutcomeCode(),
                report.getOpenTargetType(), report.getOpenTargetId(), report.getRequestId(), report.getFingerprintVersion(),
                report.getFingerprintKeyId(), report.getRequestFingerprint(), report.getTargetType(), report.getTargetId(),
                report.getClanId(), report.getTreeId(), report.getLiveClanId(), report.getLiveTreeId(), report.getLiveMemberId(), history);
    }

    private record ReportState(long version, ReportStatus status, String description, Instant scrubbedAt,
            Instant changedAt, Long reviewerId, Instant reviewStartedAt, ReportOutcome outcomeCode,
            String openTargetType, Long openTargetId, UUID requestId, Integer fingerprintVersion,
            String fingerprintKeyId, String fingerprint, String targetType, Long targetId, Long clanId,
            Long treeId, Long liveClanId, Long liveTreeId, Long liveMemberId, List<HistoryState> history) {
    }

    private record HistoryState(Long id, ReportHistoryEvent event, long reportVersion, Long actorId,
            Instant occurredAt, ReportStatus toStatus, Long targetVersion, boolean contextSealed, String note) {
    }
}
