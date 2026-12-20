package com.company.project.module.clan.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.dto.request.SuccessionCommand;
import com.company.project.module.clan.dto.response.SuccessionNoticeResponse;
import com.company.project.module.clan.dto.response.SuccessionPlanResponse;
import com.company.project.module.clan.dto.response.SuccessionRequestResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.SuccessionPlan;
import com.company.project.module.clan.entity.SuccessionRequest;
import com.company.project.module.clan.entity.SuccessionStatement;
import com.company.project.module.clan.mapper.SuccessionMapper;
import com.company.project.module.clan.repository.SuccessionEvidenceRepository;
import com.company.project.module.clan.repository.SuccessionNoticeRepository;
import com.company.project.module.clan.repository.SuccessionPlanRepository;
import com.company.project.module.clan.repository.SuccessionRequestRepository;
import com.company.project.module.clan.repository.SuccessionStatementRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.clan.service.SuccessionService;
import com.company.project.module.clan.support.ClanOwnershipWriter;
import com.company.project.module.clan.support.SuccessionAccess;
import com.company.project.module.clan.support.SuccessionNoticeWriter;
import com.company.project.module.clan.support.SuccessionRequests;
import com.company.project.module.notification.enums.NotificationStatus;
import com.company.project.module.notification.repository.NotificationRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class SuccessionServiceImpl implements SuccessionService {
    private final SuccessionAccess access;
    private final SuccessionRequests contexts;
    private final ClanAuthorization caller;
    private final SuccessionPlanRepository plans;
    private final SuccessionRequestRepository requests;
    private final SuccessionStatementRepository statements;
    private final SuccessionEvidenceRepository evidence;
    private final SuccessionNoticeRepository notices;
    private final NotificationRepository notifications;
    private final UserRepository users;
    private final ClanMembershipRepository memberships;
    private final ClanOwnershipWriter ownership;
    private final SuccessionNoticeWriter noticeWriter;
    private final SuccessionMapper mapper;
    private final AuditLogService audit;
    private final EntityManager em;
    private final Clock clock;

    @Override
    public SuccessionPlanResponse plan(Long clanId, Long branchId) {
        Clan clan = access.clan(clanId, false);
        SuccessionPlan plan = plans.findByClanIdAndScopeKey(clanId, SuccessionAccess.scope(branchId))
                .orElseThrow(() -> new ResourceNotFoundException("Succession plan", clanId));
        Long id = caller.callerId();
        if (!id.equals(clan.getOwner().getId()) && !id.equals(plan.getHolderUserId())
                && !id.equals(plan.getPrimaryUserId()) && !id.equals(plan.getBackupUserId())
                && !access.council(clanId).userIds().contains(id)) {
            throw new ResourceNotFoundException("Succession plan", clanId);
        }
        return mapper.plan(plan);
    }

    @Override
    @Transactional
    public SuccessionPlanResponse configure(Long clanId, SuccessionCommand command) {
        Clan clan = access.clan(clanId, true);
        access.member(clanId, caller.callerId(), true);
        Long holder = access.holder(clan, command.branchId());
        if (holder == null) {
            SuccessionRequests.conflict("BRANCH_HEAD_REQUIRED");
        }
        if (!caller.callerId().equals(holder) && !caller.callerId().equals(clan.getOwner().getId())) {
            throw new AccessDeniedException("Current holder or clan owner required");
        }
        access.member(clanId, command.primaryUserId(), true);
        if (command.backupUserId() != null) {
            access.member(clanId, command.backupUserId(), true);
        }
        if (holder.equals(command.primaryUserId()) || holder.equals(command.backupUserId())
                || command.primaryUserId().equals(command.backupUserId())) {
            throw new BadRequestException("Holder, primary and backup must be different users");
        }
        SuccessionPlan plan = plans.findByClanIdAndScopeKey(clanId, SuccessionAccess.scope(command.branchId()))
                .orElseGet(SuccessionPlan::new);
        if (plan.getVersion() != command.expectedVersion()) {
            SuccessionRequests.conflict("VERSION_CONFLICT");
        }
        plan.setClanId(clanId);
        plan.setBranchId(command.branchId());
        plan.setScopeKey(SuccessionAccess.scope(command.branchId()));
        plan.setHolderUserId(holder);
        plan.setHolderVersion(access.holderVersion(clan, command.branchId()));
        plan.setRevision(plan.getRevision() + 1);
        plan.setPrimaryUserId(command.primaryUserId());
        plan.setBackupUserId(command.backupUserId());
        plan.setPrimaryAcceptedRevision(null);
        plan.setBackupAcceptedRevision(null);
        plan.setRevoked(false);
        plans.saveAndFlush(plan);
        invalidate(clanId, plan.getScopeKey(), null);
        audit("SUCCESSION_PLAN_CONFIGURE", "SUCCESSION_PLAN", plan.getId(), plan.getVersion(), clanId);
        noticeWriter.write(clanId, "PLAN", plan.getId(), plan.getVersion(), "CONFIGURE",
                recipients(holder, plan.getPrimaryUserId(), plan.getBackupUserId()), false);
        return mapper.plan(plan);
    }

    @Override
    @Transactional
    public SuccessionPlanResponse acceptPlan(Long clanId, SuccessionCommand command) {
        Clan clan = access.clan(clanId, true);
        access.member(clanId, caller.callerId(), true);
        SuccessionPlan plan = plans.findByClanIdAndScopeKey(clanId, SuccessionAccess.scope(command.branchId()))
                .orElseThrow(() -> new ResourceNotFoundException("Succession plan", clanId));
        if (plan.getVersion() != command.expectedVersion()) {
            SuccessionRequests.conflict("VERSION_CONFLICT");
        }
        requirePlanCurrent(plan, clan);
        boolean primary = "PRIMARY".equals(command.choice());
        if (!caller.callerId().equals(primary ? plan.getPrimaryUserId() : plan.getBackupUserId())) {
            throw new AccessDeniedException("Only the designated nominee can respond");
        }
        if (primary) {
            plan.setPrimaryAcceptedRevision(command.accept() ? plan.getRevision() : null);
        } else {
            plan.setBackupAcceptedRevision(command.accept() ? plan.getRevision() : null);
        }
        plan.setUpdatedAt(LocalDateTime.now());
        plans.flush();
        invalidate(clanId, plan.getScopeKey(), null);
        audit("SUCCESSION_NOMINEE_RESPONSE", "SUCCESSION_PLAN", plan.getId(), plan.getVersion(), clanId);
        noticeWriter.write(clanId, "PLAN", plan.getId(), plan.getVersion(), "RESPONSE", recipients(plan.getHolderUserId()), false);
        return mapper.plan(plan);
    }

    @Override
    @Transactional
    public SuccessionRequestResponse create(Long clanId, SuccessionCommand command) {
        Clan clan = access.clan(clanId, true);
        access.member(clanId, caller.callerId(), true);
        access.member(clanId, command.candidateUserId(), true);
        Long holder = access.holder(clan, command.branchId());
        if (holder == null || holder.equals(command.candidateUserId())) {
            throw new BadRequestException("A different successor and an existing holder are required");
        }
        String scope = SuccessionAccess.scope(command.branchId());
        if (requests.findByClanIdAndScopeKeyOrderByIdDesc(clanId, scope).stream()
                .anyMatch(r -> Set.of("UNDER_REVIEW", "OBJECTION_WINDOW", "DISPUTED").contains(r.getStatus()))) {
            SuccessionRequests.conflict("SUCCESSION_REQUEST_ALREADY_OPEN");
        }
        SuccessionPlan plan = plans.findByClanIdAndScopeKey(clanId, scope).orElse(null);
        if (command.planId() != null) {
            if (plan == null || !command.planId().equals(plan.getId())) {
                throw new ResourceNotFoundException("Succession plan", command.planId());
            }
            requirePlanCurrent(plan, clan);
            boolean accepted = command.candidateUserId().equals(plan.getPrimaryUserId())
                    && Objects.equals(plan.getPrimaryAcceptedRevision(), plan.getRevision())
                    || command.candidateUserId().equals(plan.getBackupUserId())
                    && Objects.equals(plan.getBackupAcceptedRevision(), plan.getRevision());
            if (!accepted) {
                SuccessionRequests.conflict("SUCCESSOR_HAS_NOT_ACCEPTED");
            }
        } else if (plan != null && !plan.isRevoked() && holder.equals(plan.getHolderUserId())
                && plan.getHolderVersion() == access.holderVersion(clan, command.branchId())
                && (acceptedEligible(plan.getPrimaryUserId(), plan.getPrimaryAcceptedRevision(), plan, clanId)
                    || acceptedEligible(plan.getBackupUserId(), plan.getBackupAcceptedRevision(), plan, clanId))) {
            SuccessionRequests.conflict("SUCCESSION_DESIGNATION_REQUIRED");
        }
        SuccessionRequest request = new SuccessionRequest();
        request.setClanId(clanId);
        request.setBranchId(command.branchId());
        request.setScopeKey(scope);
        request.setOwnerUserId(clan.getOwner().getId());
        request.setOwnerVersion(clan.getOwnershipVersion());
        request.setHolderUserId(holder);
        request.setHolderVersion(access.holderVersion(clan, command.branchId()));
        request.setCandidateUserId(command.candidateUserId());
        request.setRequesterUserId(caller.callerId());
        request.setPlanId(command.planId());
        request.setPlanVersion(command.planId() == null ? null : plan.getVersion());
        request.setBackupCandidate(command.planId() != null && command.candidateUserId().equals(plan.getBackupUserId()));
        request.setRevision(1);
        request.setStatus("UNDER_REVIEW");
        request.setTriggerType(command.triggerType());
        request.setDescription(command.description());
        requests.saveAndFlush(request);
        changedNotice(request, "OPEN", false);
        audit("SUCCESSION_REQUEST_OPEN", "SUCCESSION_REQUEST", request.getId(), request.getVersion(), clanId);
        return response(request);
    }

    @Override
    public SuccessionRequestResponse get(Long clanId, Long requestId) {
        return response(contexts.find(clanId, requestId, false));
    }

    @Override
    public PageResponse<SuccessionRequestResponse> list(Long clanId, Pageable pageable) {
        access.clan(clanId, false);
        return PageResponse.from(requests.findByClanId(clanId, pageable).map(this::response));
    }

    @Override
    @Transactional
    public SuccessionRequestResponse amend(Long clanId, Long requestId, SuccessionCommand command) {
        SuccessionRequest request = contexts.find(clanId, requestId, true);
        SuccessionRequests.version(request, command.expectedVersion());
        SuccessionRequests.mutable(request);
        if (!caller.callerId().equals(request.getRequesterUserId()) && !caller.callerId().equals(request.getCandidateUserId())) {
            throw new AccessDeniedException("Requester or candidate required");
        }
        request.setDescription(command.description());
        request.setTriggerType(command.triggerType());
        SuccessionRequests.changed(request);
        statement(request, "AMEND", command.description(), null, false, false);
        finish(request, "AMEND", false);
        return response(request);
    }

    @Override
    @Transactional
    public SuccessionRequestResponse act(Long clanId, Long requestId, String action, SuccessionCommand command) {
        SuccessionRequest request = contexts.find(clanId, requestId, true);
        if ("execute".equals(action) && "COMPLETED".equals(request.getStatus())
                && caller.callerId().equals(request.getCandidateUserId())) {
            return response(request);
        }
        SuccessionRequests.version(request, command.expectedVersion());
        SuccessionRequests.mutable(request);
        Clan clan = access.clan(clanId, false);
        if (!"cancel".equals(action) && !contexts.current(request, clan)) {
            SuccessionRequests.conflict("SUCCESSION_AUTHORITY_CHANGED");
        }
        switch (action) {
            case "accept" -> {
                if (!caller.callerId().equals(request.getCandidateUserId())) {
                    throw new AccessDeniedException("Only the candidate can accept");
                }
                request.setCandidateAcceptedRevision(request.getRevision());
                statement(request, "CANDIDATE_ACCEPT", null, null, false, false);
                progress(request);
            }
            case "confirm" -> confirm(request, command);
            case "object" -> {
                if ("OBJECTION_WINDOW".equals(request.getStatus()) && request.getWindowEndsAt() != null
                        && !clock.instant().isBefore(request.getWindowEndsAt())) {
                    SuccessionRequests.conflict("SUCCESSION_OBJECTION_WINDOW_ENDED");
                }
                statement(request, "OBJECTION", command.reason(), null, false, false);
                request.setStatus("DISPUTED");
                request.setWindowEndsAt(null);
            }
            case "resolve" -> {
                independentCouncil(request);
                if (!"DISPUTED".equals(request.getStatus())) {
                    SuccessionRequests.conflict("SUCCESSION_NOT_DISPUTED");
                }
                statement(request, "RESOLVE", command.reason(), access.council(clanId).fingerprint(), false, false);
                SuccessionRequests.changed(request);
                request.setStatus("UNDER_REVIEW");
            }
            case "cancel" -> {
                if (!recipients(request.getRequesterUserId(), request.getCandidateUserId(), request.getHolderUserId(),
                        clan.getOwner().getId()).contains(caller.callerId())) {
                    throw new AccessDeniedException("Request participant or clan owner required");
                }
                request.setStatus("CANCELLED");
                request.setWindowEndsAt(null);
                statement(request, "CANCEL", command.reason(), null, false, false);
            }
            case "execute" -> execute(request, clan);
            default -> throw new BadRequestException("Unsupported succession action");
        }
        finish(request, action.toUpperCase(), "DISPUTED".equals(request.getStatus()) || "COMPLETED".equals(request.getStatus()));
        return response(request);
    }

    private void confirm(SuccessionRequest request, SuccessionCommand command) {
        independentCouncil(request);
        if ("CONFIRM".equals(command.decision()) && (!command.evidenceVerified()
                || request.isBackupCandidate() && !command.backupVerified())) {
            throw new BadRequestException("Evidence and backup circumstances must be explicitly verified");
        }
        if ("REJECT".equals(command.decision()) && command.reason() == null) {
            throw new BadRequestException("Rejection reason is required");
        }
        if ("CONFIRM".equals(command.decision())
                && evidence.findByRequestIdOrderById(request.getId()).stream().noneMatch(e -> "READY".equals(e.getState()))) {
            SuccessionRequests.conflict("SUCCESSION_EVIDENCE_REQUIRED");
        }
        var council = access.council(request.getClanId());
        statement(request, command.decision(), command.reason(), council.fingerprint(), command.evidenceVerified(), command.backupVerified());
        statements.flush();
        Counts counts = counts(request, council);
        if (counts.rejected() >= 2) {
            request.setStatus("REJECTED");
            request.setWindowEndsAt(null);
        } else if (counts.rejected() > 0) {
            request.setStatus("DISPUTED");
            request.setWindowEndsAt(null);
        } else {
            progress(request);
        }
    }

    private void progress(SuccessionRequest request) {
        if ("DISPUTED".equals(request.getStatus())
                || !Objects.equals(request.getCandidateAcceptedRevision(), request.getRevision())) {
            return;
        }
        var council = access.council(request.getClanId());
        if (counts(request, council).confirmed() >= 2
                && (!"OBJECTION_WINDOW".equals(request.getStatus()) || !council.fingerprint().equals(request.getWindowCouncilKey()))) {
            request.setStatus("OBJECTION_WINDOW");
            request.setWindowEndsAt(clock.instant().plus(Duration.ofDays(14)));
            request.setWindowCouncilKey(council.fingerprint());
            changedNotice(request, "WINDOW:" + request.getRevision(), true);
        }
    }

    private void execute(SuccessionRequest request, Clan clan) {
        if (!caller.callerId().equals(request.getCandidateUserId())) {
            throw new AccessDeniedException("Only the candidate can complete transfer");
        }
        if (!"OBJECTION_WINDOW".equals(request.getStatus()) || request.getWindowEndsAt() == null
                || clock.instant().isBefore(request.getWindowEndsAt())) {
            SuccessionRequests.conflict("SUCCESSION_WAITING_PERIOD");
        }
        access.member(clan.getId(), request.getCandidateUserId(), true);
        var council = access.lockedCouncil(clan.getId());
        Counts counts = counts(request, council);
        if (!council.fingerprint().equals(request.getWindowCouncilKey()) || counts.confirmed() < 2 || counts.rejected() > 0
                || !Objects.equals(request.getCandidateAcceptedRevision(), request.getRevision())) {
            SuccessionRequests.conflict("SUCCESSION_CONFIRMATIONS_STALE");
        }
        if (request.getBranchId() == null) {
            ownership.transfer(clan, request.getCandidateUserId(), caller.callerId(), request.getId());
        } else {
            var branch = access.branch(clan.getId(), request.getBranchId());
            branch.setHeadUser(users.findById(request.getCandidateUserId()).orElseThrow());
            branch.setLeadershipVersion(branch.getLeadershipVersion() + 1);
            branch.setManagementEnabled(false);
            branch.setUpdatedAt(LocalDateTime.now());
            branch.getTree().setUpdatedAt(LocalDateTime.now());
            invalidate(clan.getId(), request.getScopeKey(), request.getId());
            em.createQuery("update SuccessionPlan p set p.revoked=true, p.version=p.version+1 where p.clanId=:clan and p.scopeKey=:scope")
                    .setParameter("clan", clan.getId()).setParameter("scope", request.getScopeKey()).executeUpdate();
        }
        request.setStatus("COMPLETED");
        request.setCompletedAt(clock.instant());
        statement(request, "COMPLETE", null, council.fingerprint(), true, request.isBackupCandidate());
    }

    @Override
    @Transactional
    public void appointBranchHead(Long clanId, Long branchId, SuccessionCommand command) {
        Clan clan = access.clan(clanId, true);
        caller.requireOwner(clan);
        User head = access.member(clanId, command.candidateUserId(), true);
        var branch = access.branch(clanId, branchId);
        if (branch.getLeadershipVersion() != command.expectedVersion()) {
            SuccessionRequests.conflict("VERSION_CONFLICT");
        }
        branch.setHeadUser(head);
        branch.setLeadershipVersion(branch.getLeadershipVersion() + 1);
        branch.setManagementEnabled(false);
        branch.setUpdatedAt(LocalDateTime.now());
        branch.getTree().setUpdatedAt(LocalDateTime.now());
        invalidate(clanId, SuccessionAccess.scope(branchId), null);
        em.createQuery("update SuccessionPlan p set p.revoked=true, p.version=p.version+1 where p.clanId=:clan and p.branchId=:branch")
                .setParameter("clan", clanId).setParameter("branch", branchId).executeUpdate();
        em.flush();
        audit("BRANCH_HEAD_APPOINT", "FAMILY_BRANCH", branchId, branch.getLeadershipVersion(), clanId);
        noticeWriter.write(clanId, "BRANCH", branchId, branch.getLeadershipVersion(), "APPOINT", recipients(head.getId()), false);
    }

    private void independentCouncil(SuccessionRequest request) {
        access.requireCouncil(access.council(request.getClanId()));
        if (recipients(request.getRequesterUserId(), request.getCandidateUserId(), request.getHolderUserId()).contains(caller.callerId())) {
            throw new AccessDeniedException("Independent council reviewer required");
        }
    }

    private Counts counts(SuccessionRequest request, SuccessionAccess.Council council) {
        Map<Long, SuccessionStatement> latest = new HashMap<>();
        for (SuccessionStatement statement : statements.findByRequestIdOrderById(request.getId())) {
            if (statement.getRevision() == request.getRevision() && Set.of("CONFIRM", "REJECT").contains(statement.getKind())
                    && council.userIds().contains(statement.getActorUserId())
                    && council.fingerprint().equals(statement.getAuthorityKey())
                    && !recipients(request.getRequesterUserId(), request.getCandidateUserId(), request.getHolderUserId()).contains(statement.getActorUserId())) {
                latest.put(statement.getActorUserId(), statement);
            }
        }
        int confirmed = (int) latest.values().stream().filter(s -> "CONFIRM".equals(s.getKind()) && s.isEvidenceVerified()
                && (!request.isBackupCandidate() || s.isBackupVerified())).count();
        int rejected = (int) latest.values().stream().filter(s -> "REJECT".equals(s.getKind())).count();
        return new Counts(confirmed, rejected);
    }

    private SuccessionRequestResponse response(SuccessionRequest request) {
        Clan clan = access.clan(request.getClanId(), false);
        return mapper.request(request, counts(request, access.council(request.getClanId())).confirmed(), contexts.current(request, clan),
                contexts.details(request), caller.callerId(), evidence.findByRequestIdOrderById(request.getId()),
                statements.findByRequestIdOrderById(request.getId()));
    }

    private void requirePlanCurrent(SuccessionPlan plan, Clan clan) {
        if (plan.isRevoked() || !Objects.equals(plan.getHolderUserId(), access.holder(clan, plan.getBranchId()))
                || plan.getHolderVersion() != access.holderVersion(clan, plan.getBranchId())) {
            SuccessionRequests.conflict("SUCCESSION_PLAN_STALE");
        }
    }

    private boolean acceptedEligible(Long id, Long revision, SuccessionPlan plan, Long clanId) {
        return id != null && Objects.equals(revision, plan.getRevision())
                && users.findById(id).filter(u -> u.getStatus() == UserStatus.ACTIVE && u.isEmailVerified()).isPresent()
                && memberships.existsByUserIdAndClanIdAndStatus(id, clanId, MembershipStatus.ACTIVE);
    }

    private void statement(SuccessionRequest request, String kind, String reason, String key, boolean verified, boolean backup) {
        SuccessionStatement statement = new SuccessionStatement();
        statement.setRequestId(request.getId());
        statement.setRevision(request.getRevision());
        statement.setActorUserId(caller.callerId());
        statement.setKind(kind);
        statement.setReason(reason);
        statement.setAuthorityKey(key);
        statement.setEvidenceVerified(verified);
        statement.setBackupVerified(backup);
        statements.save(statement);
    }

    private void invalidate(Long clanId, String scope, Long except) {
        if ("CLAN_OWNER".equals(scope)) {
            em.createQuery("update InactivitySuccession p set p.status='INVALIDATED', p.warningAt=null, "
                            + "p.transferAfter=null, p.version=p.version+1 where p.clanId=:clan "
                            + "and p.status in ('PENDING','ACTIVE','WAITING')")
                    .setParameter("clan", clanId).executeUpdate();
        }
        em.createQuery("update SuccessionRequest r set r.status='INVALIDATED', r.version=r.version+1 "
                        + "where r.clanId=:clan and r.scopeKey=:scope and r.status in ('UNDER_REVIEW','OBJECTION_WINDOW','DISPUTED') "
                        + "and (:except is null or r.id<>:except)")
                .setParameter("clan", clanId).setParameter("scope", scope).setParameter("except", except).executeUpdate();
    }

    private void finish(SuccessionRequest request, String action, boolean allMembers) {
        request.setUpdatedAt(LocalDateTime.now());
        requests.flush();
        audit("SUCCESSION_" + action, "SUCCESSION_REQUEST", request.getId(), request.getVersion(), request.getClanId());
        changedNotice(request, action, allMembers);
    }

    private void changedNotice(SuccessionRequest request, String action, boolean allMembers) {
        Set<Long> recipients = new HashSet<>(access.council(request.getClanId()).userIds());
        recipients.addAll(recipients(request.getHolderUserId(), request.getCandidateUserId(), request.getRequesterUserId()));
        noticeWriter.write(request.getClanId(), "REQUEST", request.getId(), request.getVersion(), action, recipients, allMembers);
    }

    private void audit(String action, String type, Long id, long version, Long clanId) {
        audit.append(new AuditEntry(caller.callerId(), action, type, id, Map.of("clanId", clanId, "version", version)));
    }

    private static Set<Long> recipients(Long... ids) {
        return Arrays.stream(ids).filter(Objects::nonNull).collect(Collectors.toSet());
    }

    @Override
    public PageResponse<SuccessionNoticeResponse> inbox(Long clanId, Pageable pageable) {
        access.clan(clanId, false);
        return PageResponse.from(notices.findByRecipientUserIdAndClanId(caller.callerId(), clanId, pageable).map(notice -> {
            var notification = notifications.findById(notice.getNotificationId()).orElseThrow();
            return new SuccessionNoticeResponse(notice.getId(), clanId, notice.getReferenceType(), notice.getReferenceId(),
                    notification.getTitle(), notification.getStatus(), notice.getCreatedAt());
        }));
    }

    @Override
    @Transactional
    public void readNotice(Long clanId, Long noticeId) {
        access.clan(clanId, false);
        var notice = notices.findById(noticeId).filter(n -> n.getClanId().equals(clanId)
                && n.getRecipientUserId().equals(caller.callerId()))
                .orElseThrow(() -> new ResourceNotFoundException("Notification", noticeId));
        var notification = notifications.findById(notice.getNotificationId()).orElseThrow();
        notification.setStatus(NotificationStatus.READ);
    }

    private record Counts(int confirmed, int rejected) {}
}
