package com.company.project.module.moderation.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.moderation.dto.request.ConcludeReportRequest;
import com.company.project.module.moderation.dto.request.CreateReportRequest;
import com.company.project.module.moderation.dto.request.StartReportReviewRequest;
import com.company.project.module.moderation.dto.response.ReportDetailResponse;
import com.company.project.module.moderation.dto.response.ReportHistoryResponse;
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
import com.company.project.module.moderation.enums.ReportProvenance;
import com.company.project.module.moderation.enums.ReportReviewAvailability;
import com.company.project.module.moderation.enums.ReportStatus;
import com.company.project.module.moderation.enums.ReportTargetType;
import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.mapper.ReportMapper;
import com.company.project.module.moderation.model.ReportActionEvidence;
import com.company.project.module.moderation.model.ReportActorEvidence;
import com.company.project.module.moderation.model.ReportAssessment;
import com.company.project.module.moderation.model.ReportScope;
import com.company.project.module.moderation.model.ReportPageEntry;
import com.company.project.module.moderation.model.ReportTargetSnapshot;
import com.company.project.module.moderation.repository.ReportContextActorRepository;
import com.company.project.module.moderation.repository.ReportHistoryRepository;
import com.company.project.module.moderation.repository.ReportRepository;
import com.company.project.module.moderation.service.ReportService;
import com.company.project.module.moderation.support.ReportConstraintViolation;
import com.company.project.module.moderation.support.ReportFingerprint;
import com.company.project.module.moderation.support.ReportInput;
import com.company.project.module.moderation.support.ReportPages;
import com.company.project.module.moderation.support.ReportPolicy;
import com.company.project.module.moderation.support.ReportQuotaLedger;
import com.company.project.module.moderation.support.ReportQuotaAdmission;
import com.company.project.module.moderation.support.ReportReviewEligibility;
import com.company.project.module.moderation.support.ReportTargetAccess;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.hibernate.JDBCException;

import java.security.MessageDigest;
import java.sql.SQLException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
class ReportServiceImpl implements ReportService {
    private final ReportRepository reports;
    private final ReportHistoryRepository histories;
    private final ReportContextActorRepository actors;
    private final AuditLogRepository audits;
    private final ReportTargetAccess access;
    private final ReportPolicy policy;
    private final ReportQuotaLedger quotaLedger;
    private final ReportQuotaAdmission quotaAdmission;
    private final ReportMapper mapper;
    private final EntityManager em;
    private final PlatformTransactionManager transactions;

    @Override
    public ReportSubmissionResponse submit(Long userId, Long clanId, CreateReportRequest request) {
        ReportInput.id(clanId);
        Created created;
        try {
            created = tx(() -> create(userId, clanId, request));
        } catch (RuntimeException error) {
            String constraint = ReportConstraintViolation.recognizedName(error);
            if ("uk_report_request".equals(constraint) || "uk_report_open".equals(constraint)) {
                // The failed transaction is over. Never replay from its poisoned persistence context.
                created = tx(() -> {
                    access.caller(userId);
                    Report existing = replay(userId, clanId, request);
                    if (existing == null) {
                        throw ReportException.conflict("ALREADY_OPEN");
                    }
                    return new Created(false, existing.getId());
                });
            } else if (constraint != null) {
                throw ReportException.conflict("TARGET_UNAVAILABLE");
            } else {
                throw error;
            }
        }
        Long reportId = created.id();
        return new ReportSubmissionResponse(created.created(), tx(() -> receipt(view(userId, null, reportId))));
    }

    private Created create(Long userId, Long clanId, CreateReportRequest request) {
        User caller = access.caller(userId);
        Report existing = replay(userId, clanId, request);
        if (existing != null) {
            return new Created(false, existing.getId());
        }
        ReportTargetSnapshot target = access.resolve(userId, clanId, request.target());
        existing = replay(userId, clanId, request);
        if (existing != null) {
            return new Created(false, existing.getId());
        }
        policy.requireIntake(userId, clanId);
        if (reports.existsByReporterIdAndOpenTargetTypeAndOpenTargetIdAndRecordOrigin(userId,
                target.type().name(), target.id(), ReportOrigin.MVP)) {
            throw ReportException.conflict("ALREADY_OPEN");
        }
        String keyId = policy.currentKeyId();
        if (keyId == null || !keyId.matches("[A-Za-z0-9_-]{1,64}")) {
            throw ReportException.unavailable();
        }
        String digest = digest(keyId, userId, clanId, request);
        ReportAssessment assessment = assessment(target);
        List<ReportActorEvidence> context = context(target, assessment, userId, request.concernsOwner(), List.of());
        Instant admittedAt = quotaAdmission.admitCase(userId, clanId, quotaLedger::lockAdmission);
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Report report = Report.builder().recordOrigin(ReportOrigin.MVP).reporter(caller)
                .targetType(target.type().name()).targetId(target.id()).reason(request.reasonCode()).description(request.description())
                .status(ReportStatus.PENDING).submittedAt(now).changedAt(now).clanId(clanId).treeId(target.treeId())
                .websiteScopeId(target.type() == ReportTargetType.POST ? target.websiteId() : null)
                .liveClanId(clanId).liveTreeId(target.treeId()).liveWebsiteId(target.websiteId())
                .livePostId(target.type() == ReportTargetType.POST ? target.id() : null)
                .liveMemberId(target.type() == ReportTargetType.FAMILY_MEMBER ? target.id() : null)
                .liveRelationshipId(target.type() == ReportTargetType.FAMILY_RELATIONSHIP ? target.id() : null)
                .concernsOwner(request.concernsOwner()).requestId(request.requestId()).requestFingerprint(digest)
                .fingerprintVersion(ReportFingerprint.VERSION).fingerprintKeyId(keyId)
                .openTargetType(target.type().name()).openTargetId(target.id()).build();
        reports.saveAndFlush(report);
        append(report, caller, ReportHistoryEvent.SUBMITTED, null, target, assessment, context, null, null, null);
        quotaLedger.append(report.getId(), userId, clanId, admittedAt);
        return new Created(true, report.getId());
    }

    private Report replay(Long userId, Long clanId, CreateReportRequest request) {
        Report report = reports.findByReporterIdAndRequestIdAndRecordOrigin(userId, request.requestId(), ReportOrigin.MVP).orElse(null);
        if (report == null) {
            return null;
        }
        if (!Integer.valueOf(ReportFingerprint.VERSION).equals(report.getFingerprintVersion())) {
            throw ReportException.unavailable();
        }
        String actual = digest(report.getFingerprintKeyId(), userId, clanId, request);
        if (!MessageDigest.isEqual(actual.getBytes(StandardCharsets.US_ASCII), report.getRequestFingerprint().getBytes(StandardCharsets.US_ASCII))) {
            throw ReportException.conflict("REQUEST_REUSED");
        }
        return report;
    }

    private String digest(String keyId, Long userId, Long clanId, CreateReportRequest request) {
        String digest = policy.fingerprint(keyId, userId, clanId, request.semanticInput());
        if (digest == null || !digest.matches("[a-f0-9]{64}")) {
            throw ReportException.unavailable();
        }
        return digest;
    }

    @Override
    public PageResponse<ReportReceiptResponse> ownList(Long userId, int page, int size, ReportStatus status) {
        PageRequest paging = paging(page, size);
        Page<ReportPageEntry> entries = page(() -> {
            access.caller(userId);
            return reports.ownPage(userId, status, paging);
        });
        List<ReportReceiptResponse> content = entries.stream().map(entry -> tx(() ->
                mapper.receipt(entry, view(userId, null, entry.id()).availability()))).toList();
        return PageResponse.from(entries, content);
    }

    @Override
    public ReportDetailResponse ownDetail(Long userId, Long reportId) {
        ReportInput.id(reportId);
        return tx(() -> detail(view(userId, null, reportId), false));
    }

    @Override
    public PageResponse<ReportQueueResponse> queue(Long userId, Long clanId, int page, int size, ReportStatus status) {
        ReportInput.id(clanId);
        PageRequest paging = paging(page, size);
        Page<ReportPageEntry> entries = page(() -> {
            access.caller(userId);
            access.owner(userId, clanId);
            return reports.managedPage(clanId, status, paging);
        });
        // One short target scope per transaction avoids cross-tree lock-order inversion in a page.
        List<ReportQueueResponse> content = entries.stream().map(entry -> tx(() -> {
            View view = view(userId, clanId, entry.id());
            boolean readable = ownerContent(view);
            return new ReportQueueResponse(mapper.receipt(entry, view.availability()), readable, readable ? view.target().selector() : null,
                    readable ? view.report().getReason() : null);
        })).toList();
        return PageResponse.from(entries, content);
    }

    @Override
    public ReportDetailResponse detail(Long userId, Long clanId, Long reportId) {
        ReportInput.id(clanId);
        ReportInput.id(reportId);
        return tx(() -> detail(view(userId, clanId, reportId), true));
    }

    @Override
    public List<ReportHistoryResponse> history(Long userId, Long clanId, Long reportId) {
        ReportInput.id(clanId);
        ReportInput.id(reportId);
        return tx(() -> {
            View view = view(userId, clanId, reportId);
            if (!ownerContent(view)) {
                throw ReportException.notFound();
            }
            return view.history().stream().map(mapper::history).toList();
        });
    }

    @Override
    public ReportReceiptResponse start(Long userId, Long clanId, Long reportId, StartReportReviewRequest request) {
        ReportInput.id(clanId);
        ReportInput.id(reportId);
        return tx(() -> {
            View view = view(userId, clanId, reportId);
            eligible(view);
            version(view, request.expectedVersion(), request.expectedTargetVersion());
            Report report = view.report();
            if (report.getStatus() != ReportStatus.PENDING) {
                throw ReportException.conflict("STATE_CONFLICT");
            }
            Instant now = commandTime(report);
            report.setStatus(ReportStatus.REVIEWING);
            report.setReviewerId(userId);
            report.setReviewStartedAt(now);
            report.setChangedAt(now);
            reports.flush();
            append(report, em.getReference(User.class, userId), ReportHistoryEvent.REVIEW_STARTED, ReportStatus.PENDING,
                    view.target(), view.assessment(), context(view.target(), view.assessment(), report.getReporter().getId(),
                            false, List.of()), null, null, null);
            return mapper.receipt(report, ReportReviewAvailability.AVAILABLE);
        });
    }

    @Override
    public ReportReceiptResponse conclude(Long userId, Long clanId, Long reportId, ConcludeReportRequest request) {
        ReportInput.id(clanId);
        ReportInput.id(reportId);
        return tx(() -> {
            View view = view(userId, clanId, reportId);
            eligible(view);
            Report report = view.report();
            if (report.getReviewerId() != null && !userId.equals(report.getReviewerId())) {
                throw ReportException.forbidden();
            }
            version(view, request.expectedVersion(), request.expectedTargetVersion());
            if (report.getStatus() != ReportStatus.REVIEWING) {
                throw ReportException.conflict("STATE_CONFLICT");
            }
            ReportHistory started = view.history().stream().filter(h -> h.getEventType() == ReportHistoryEvent.REVIEW_STARTED)
                    .findFirst().orElseThrow(() -> ReportException.conflict("STATE_CONFLICT"));
            long reviewedVersion = started.getObservedTargetVersion();
            ReportActionEvidence action = null;
            List<ReportActorEvidence> extra = List.of();
            if (request.decision() == ReportStatus.RESOLVED) {
                if (!policy.supportsAction(request.actionReference().type())) {
                    throw ReportException.unsupportedAction();
                }
                action = policy.verifyAction(view.target(), reviewedVersion, request.actionReference())
                        .orElseThrow(() -> ReportException.conflict("ACTION_UNVERIFIABLE"));
                validateAction(view, request, reviewedVersion, action);
                extra = List.of(new ReportActorEvidence(action.actorId(), ReportActorKind.REMEDIAL_ACTOR,
                        action.kind(), action.id(), action.afterVersion(), view.assessment().policyVersion()));
            } else if (view.target().version() != reviewedVersion) {
                throw ReportException.conflict("TARGET_CHANGED");
            }
            List<ReportActorEvidence> context = context(view.target(), view.assessment(), report.getReporter().getId(), false, extra);
            if (context.stream().anyMatch(a -> a.actorId().equals(userId))) {
                throw ReportException.forbidden();
            }
            report.setStatus(request.decision());
            report.setOutcomeCode(request.outcomeCode());
            report.setChangedAt(commandTime(report));
            report.setOpenTargetType(null);
            report.setOpenTargetId(null);
            reports.flush();
            append(report, em.getReference(User.class, userId), ReportHistoryEvent.CONCLUDED, ReportStatus.REVIEWING,
                    view.target(), view.assessment(), context, request, reviewedVersion, action);
            return mapper.receipt(report, ReportReviewAvailability.AVAILABLE);
        });
    }

    private View view(Long userId, Long clanId, Long reportId) {
        access.caller(userId);
        ReportScope scope;
        if (clanId == null) {
            scope = reports.ownScope(reportId, userId).orElseThrow(ReportException::notFound);
        } else {
            access.owner(userId, clanId);
            scope = reports.managedScope(reportId, clanId).orElseThrow(ReportException::notFound);
        }
        ReportTargetSnapshot target = access.current(userId, scope);
        reports.lockId(reportId, scope.clanId()).orElseThrow(ReportException::notFound);
        Report report = em.find(Report.class, reportId);
        em.refresh(report);
        List<ReportHistory> history = histories.findByReportIdOrderByIdAsc(reportId);
        ReportAssessment assessment = target == null ? ReportAssessment.unknown() : assessment(target);
        ReportReviewAvailability availability = availability(report, target, assessment, history);
        return new View(report, target, assessment, history, availability);
    }

    private ReportAssessment assessment(ReportTargetSnapshot target) {
        ReportAssessment assessment = policy.assess(target);
        if (assessment == null || assessment.provenance() == null
                || assessment.provenance() == ReportProvenance.SUFFICIENT
                    && (assessment.policyVersion() == null || !assessment.policyVersion().matches("[A-Za-z0-9_-]{1,64}"))) {
            throw ReportException.unavailable();
        }
        return assessment;
    }

    private ReportReviewAvailability availability(Report report, ReportTargetSnapshot target,
            ReportAssessment assessment, List<ReportHistory> history) {
        if (target == null || report.getDescriptionScrubbedAt() != null || report.getDescription() == null) {
            return ReportReviewAvailability.TARGET_UNAVAILABLE;
        }
        if (!target.ownerActive()) {
            return ReportReviewAvailability.REVIEW_UNAVAILABLE;
        }
        List<Long> conflicts = new ArrayList<>(actors.findByHistoryReportIdOrderByIdAsc(report.getId()).stream()
                .map(a -> a.getActor().getId()).distinct().toList());
        List<ReportActorEvidence> current = context(target, assessment, report.getReporter().getId(), false, List.of());
        current.stream().map(ReportActorEvidence::actorId).filter(id -> !conflicts.contains(id)).forEach(conflicts::add);
        boolean trusted = !history.isEmpty() && history.stream().allMatch(h -> h.isContextSealed()
                && h.getProvenance() == ReportProvenance.SUFFICIENT && Objects.equals(h.getPolicyVersion(), assessment.policyVersion()));
        if (!trusted || !ReportReviewEligibility.independent(target.ownerId(), target.ownerId(), report.getReporter().getId(),
                assessment.provenance(), conflicts)) {
            return ReportReviewAvailability.INDEPENDENT_REVIEW_REQUIRED;
        }
        return ReportReviewAvailability.AVAILABLE;
    }

    private ReportDetailResponse detail(View view, boolean owner) {
        boolean content = owner ? ownerContent(view) : view.target() != null && view.report().getDescriptionScrubbedAt() == null
                && view.report().getDescription() != null;
        ReportDetailResponse.Review review = null;
        if (content && owner) {
            Long submitted = view.history().stream().filter(h -> h.getEventType() == ReportHistoryEvent.SUBMITTED)
                    .map(ReportHistory::getObservedTargetVersion).findFirst().orElse(null);
            Long started = view.history().stream().filter(h -> h.getEventType() == ReportHistoryEvent.REVIEW_STARTED)
                    .map(ReportHistory::getObservedTargetVersion).findFirst().orElse(null);
            String note = view.history().stream().filter(h -> h.getEventType() == ReportHistoryEvent.CONCLUDED)
                    .map(ReportHistory::getNote).filter(Objects::nonNull).findFirst().orElse(null);
            review = new ReportDetailResponse.Review(view.report().getReviewerId(), view.report().getReviewStartedAt(),
                    submitted, started, view.target().version(), note);
        }
        return new ReportDetailResponse(receipt(view), content ? mapper.submitted(view.report(), view.target()) : null, review);
    }

    private boolean ownerContent(View view) {
        return view.availability() == ReportReviewAvailability.AVAILABLE;
    }

    private ReportReceiptResponse receipt(View view) {
        return mapper.receipt(view.report(), view.availability());
    }

    private void eligible(View view) {
        if (view.target() == null || view.availability() == ReportReviewAvailability.TARGET_UNAVAILABLE) {
            throw ReportException.conflict("TARGET_UNAVAILABLE");
        }
        if (view.availability() != ReportReviewAvailability.AVAILABLE) {
            throw ReportException.forbidden();
        }
    }

    private void version(View view, long expected, long targetExpected) {
        if (expected < 0 || targetExpected < 0) {
            throw ReportException.invalid();
        }
        if (view.report().getVersion() != expected) {
            throw ReportException.conflict("VERSION_CONFLICT");
        }
        if (view.target().version() != targetExpected) {
            throw ReportException.conflict("TARGET_CHANGED");
        }
        if (expected == Long.MAX_VALUE) {
            throw ReportException.conflict("STATE_CONFLICT");
        }
    }

    private void validateAction(View view, ConcludeReportRequest request, long before, ReportActionEvidence action) {
        if (!Objects.equals(action.kind(), request.actionReference().type()) || !Objects.equals(action.id(), request.actionReference().id())
                || !Objects.equals(action.clanId(), view.target().clanId()) || action.targetType() != view.target().type()
                || !Objects.equals(action.targetId(), view.target().id()) || action.actorId() == null || action.actorId() <= 0
                || action.actorId().equals(view.target().ownerId()) || action.beforeVersion() != before
                || action.afterVersion() != view.target().version() || action.afterVersion() <= before) {
            throw ReportException.conflict("ACTION_UNVERIFIABLE");
        }
    }

    private List<ReportActorEvidence> context(ReportTargetSnapshot target, ReportAssessment assessment, Long reporter,
            boolean concernsOwner, List<ReportActorEvidence> extra) {
        List<ReportActorEvidence> all = new ArrayList<>();
        all.add(ReportActorEvidence.binding(reporter, ReportActorKind.REPORTER));
        if (concernsOwner) {
            all.add(ReportActorEvidence.binding(target.ownerId(), ReportActorKind.CONCERNED_OWNER));
        }
        all.addAll(target.knownActors());
        all.addAll(assessment.actors());
        all.addAll(extra);
        Map<String, ReportActorEvidence> unique = new LinkedHashMap<>();
        for (ReportActorEvidence evidence : all) {
            if (evidence == null || evidence.actorId() == null || evidence.actorId() <= 0 || evidence.kind() == null) {
                throw ReportException.unavailable();
            }
            if (evidence.sourceKind() != null && (!evidence.sourceKind().matches("[A-Z_]{1,64}")
                    || evidence.sourceId() == null || evidence.sourceId() <= 0 || evidence.sourceVersion() == null
                    || evidence.sourceVersion() < 0 || evidence.policyVersion() == null
                    || !evidence.policyVersion().matches("[A-Za-z0-9_-]{1,64}"))
                    || evidence.sourceKind() == null && (evidence.sourceId() != null || evidence.sourceVersion() != null || evidence.policyVersion() != null)) {
                throw ReportException.unavailable();
            }
            String key = evidence.actorId() + ":" + evidence.kind();
            // The schema stores one evidence per actor/kind. Repeated sources must not erase that conflict.
            unique.putIfAbsent(key, evidence);
            if (unique.size() > ReportPages.MAX_CONTEXT_ACTORS) {
                throw ReportException.unavailable();
            }
        }
        return List.copyOf(unique.values());
    }

    private void append(Report report, User actor, ReportHistoryEvent event, ReportStatus from, ReportTargetSnapshot target,
            ReportAssessment assessment, List<ReportActorEvidence> context, ConcludeReportRequest conclusion,
            Long reviewedVersion, ReportActionEvidence action) {
        AuditLog audit = audits.saveAndFlush(AuditLog.builder().actor(actor).action("REPORT_" + event.name())
                .entityType("REPORT").entityId(report.getId()).details("{\"version\":" + report.getVersion() + "}").build());
        ReportLifecycleSlot slot = switch (event) {
            case SUBMITTED -> ReportLifecycleSlot.SUBMIT;
            case REVIEW_STARTED -> ReportLifecycleSlot.START;
            case CONCLUDED -> ReportLifecycleSlot.CONCLUDE;
            default -> throw ReportException.invalid();
        };
        ReportHistory history = ReportHistory.builder().report(report).actor(actor).audit(audit).eventType(event).lifecycleSlot(slot)
                .reportVersion(report.getVersion()).occurredAt(report.getChangedAt()).fromStatus(from).toStatus(report.getStatus())
                .ownerId(target.ownerId()).observedTargetVersion(target.version()).provenance(assessment.provenance())
                .policyVersion(assessment.policyVersion()).outcomeCode(conclusion == null ? null : conclusion.outcomeCode())
                .reviewedTargetVersion(reviewedVersion).currentTargetVersion(conclusion == null ? null : target.version())
                .note(conclusion == null ? null : conclusion.note()).build();
        if (action != null) {
            history.setActionKind(action.kind());
            history.setActionId(action.id());
            history.setRemedialActorId(action.actorId());
            history.setActionBeforeVersion(action.beforeVersion());
            history.setActionAfterVersion(action.afterVersion());
        }
        histories.saveAndFlush(history);
        for (ReportActorEvidence evidence : context) {
            actors.save(ReportContextActor.builder().history(history).actor(em.getReference(User.class, evidence.actorId()))
                    .actorKind(evidence.kind()).sourceKind(evidence.sourceKind()).sourceId(evidence.sourceId())
                    .sourceVersion(evidence.sourceVersion()).policyVersion(evidence.policyVersion()).build());
        }
        actors.flush();
        history.setContextSealed(true);
        histories.flush();
    }

    private Instant commandTime(Report report) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return now.isBefore(report.getChangedAt()) ? report.getChangedAt() : now;
    }

    private PageRequest paging(int page, int size) {
        try {
            return ReportPages.receipts(page, size);
        } catch (IllegalArgumentException error) {
            throw ReportException.invalid();
        }
    }

    private <T> T tx(Supplier<T> work) {
        return tx(work, TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    private <T> T tx(Supplier<T> work, int isolation) {
        TransactionTemplate transaction = new TransactionTemplate(transactions);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(isolation);
        return Objects.requireNonNull(transaction.execute(status -> work.get()));
    }

    private <T> T page(Supplier<T> read) {
        try {
            return tx(read, TransactionDefinition.ISOLATION_REPEATABLE_READ);
        } catch (RuntimeException first) {
            if (!serializationFailure(first)) {
                throw first;
            }
        }
        // Only this side-effect-free metadata read is retried, after its transaction has ended.
        try {
            return tx(read, TransactionDefinition.ISOLATION_REPEATABLE_READ);
        } catch (RuntimeException second) {
            if (serializationFailure(second)) {
                throw ReportException.storeUnavailable();
            }
            throw second;
        }
    }

    private boolean serializationFailure(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && "40001".equals(sql.getSQLState())
                    || cause instanceof JDBCException jdbc && "40001".equals(jdbc.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private record Created(boolean created, Long id) {
    }

    private record View(Report report, ReportTargetSnapshot target, ReportAssessment assessment,
            List<ReportHistory> history, ReportReviewAvailability availability) {
    }
}
