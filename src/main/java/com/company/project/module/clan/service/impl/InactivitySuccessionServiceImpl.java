package com.company.project.module.clan.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.dto.request.InactivityConsentRequest;
import com.company.project.module.clan.dto.request.InactivitySuccessionRequest;
import com.company.project.module.clan.dto.response.InactivitySuccessionResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.InactivitySuccession;
import com.company.project.module.clan.entity.SuccessionPlan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.InactivitySuccessionRepository;
import com.company.project.module.clan.repository.SuccessionPlanRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.clan.service.InactivitySuccessionService;
import com.company.project.module.clan.support.ClanOwnershipWriter;
import com.company.project.module.clan.support.SuccessionNoticeWriter;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class InactivitySuccessionServiceImpl implements InactivitySuccessionService {
    private final ClanRepository clans;
    private final InactivitySuccessionRepository policies;
    private final SuccessionPlanRepository plans;
    private final ClanMembershipRepository memberships;
    private final UserRepository users;
    private final ClanAuthorization caller;
    private final ClanOwnershipWriter ownership;
    private final SuccessionNoticeWriter notices;
    private final MailService mail;
    private final AuditLogService audit;
    private final EntityManager em;
    private final Clock clock;

    private Clan lock(Long clanId) {
        clans.lockId(clanId).orElseThrow(() -> new ResourceNotFoundException("Clan", clanId));
        Clan clan = clans.findById(clanId).orElseThrow();
        em.refresh(clan, LockModeType.PESSIMISTIC_WRITE);
        return clan;
    }

    private InactivitySuccession policy(Long clanId) {
        var row = policies.findById(clanId).orElse(null);
        if (row != null) { em.refresh(row); }
        return row;
    }

    private void owner(Clan clan) {
        caller.caller();
        caller.requireOwner(clan);
    }

    private SuccessionPlan plan(Long clanId) {
        var row = plans.findByClanIdAndScopeKey(clanId, "CLAN_OWNER").orElse(null);
        if (row != null) { em.refresh(row); }
        return row;
    }

    private boolean current(Clan clan, SuccessionPlan plan, InactivitySuccession row) {
        return clan.getOwner() != null && clan.getOwner().getId().equals(row.getOwnerId())
                && clan.getOwnershipVersion() == row.getOwnershipVersion()
                && plan != null && !plan.isRevoked() && plan.getId().equals(row.getPlanId())
                && plan.getRevision() == row.getPlanRevision()
                && plan.getHolderUserId().equals(row.getOwnerId())
                && plan.getHolderVersion() == row.getOwnershipVersion()
                && plan.getPrimaryUserId().equals(row.getCandidateId())
                && ("PENDING".equals(row.getStatus())
                    || Objects.equals(plan.getPrimaryAcceptedRevision(), plan.getRevision()));
    }

    private User lockedUser(Long id) {
        User user = users.findById(id).orElseThrow(() -> new ResourceNotFoundException("User", id));
        em.refresh(user, LockModeType.PESSIMISTIC_WRITE);
        return user;
    }

    private void lockParticipants(InactivitySuccession row) {
        for (Long id : new TreeSet<>(Set.of(row.getOwnerId(), row.getCandidateId()))) {
            lockedUser(id);
        }
    }

    private boolean eligible(InactivitySuccession row) {
        var owner = users.findById(row.getOwnerId()).orElseThrow();
        var candidate = users.findById(row.getCandidateId()).orElseThrow();
        if (owner.getStatus() != UserStatus.ACTIVE || candidate.getStatus() != UserStatus.ACTIVE
                || !candidate.isEmailVerified()) { return false; }
        var member = memberships.findByUserIdAndClanId(row.getCandidateId(), row.getClanId()).orElse(null);
        if (member == null) { return false; }
        em.refresh(member, LockModeType.PESSIMISTIC_WRITE);
        return member.getStatus() == MembershipStatus.ACTIVE;
    }

    private Instant activity(InactivitySuccession row) {
        Instant actual = users.findById(row.getOwnerId()).orElseThrow().getLastInteractiveAt();
        Instant baseline = row.getLastActivityAt();
        return actual != null && actual.isAfter(baseline) ? actual : baseline;
    }

    private void resetOnReturn(InactivitySuccession row) {
        Instant latest = activity(row);
        if (latest.isAfter(row.getLastActivityAt())) {
            row.setLastActivityAt(latest);
            if ("WAITING".equals(row.getStatus())) {
                row.setStatus("ACTIVE");
                row.setWarningAt(null);
                row.setTransferAfter(null);
                notice(row, "RETURNED");
            }
        }
    }

    @Override
    public InactivitySuccessionResponse get(Long clanId) {
        Clan clan = lock(clanId);
        caller.caller();
        var row = policy(clanId);
        boolean isOwner = clan.getOwner() != null && clan.getOwner().getId().equals(caller.callerId());
        if (!isOwner) {
            boolean member = memberships.existsByUserIdAndClanIdAndStatus(caller.callerId(), clanId, MembershipStatus.ACTIVE);
            boolean participant = row != null && (caller.callerId().equals(row.getCandidateId())
                    || caller.callerId().equals(row.getOwnerId()));
            if (!member) {
                throw new AccessDeniedException("Owner or nominated member required");
            }
            if (!participant) {
                var nominated = plan(clanId);
                boolean currentNominee = nominated != null && !nominated.isRevoked()
                        && caller.callerId().equals(nominated.getPrimaryUserId())
                        && nominated.getHolderUserId().equals(clan.getOwner().getId())
                        && nominated.getHolderVersion() == clan.getOwnershipVersion();
                if (!currentNominee) {
                    throw new AccessDeniedException("Owner or nominated member required");
                }
                // A new nominee has no automatic policy yet; do not reveal a prior nominee's policy.
                return response(clanId, null);
            }
        }
        if (row != null && Set.of("PENDING", "ACTIVE", "WAITING").contains(row.getStatus())) {
            if (!current(clan, plan(clanId), row)) {
                row.setStatus("INVALIDATED");
                row.setWarningAt(null);
                row.setTransferAfter(null);
                notice(row, "INVALIDATED");
            } else {
                lockParticipants(row);
                resetOnReturn(row);
            }
            policies.flush();
        }
        return response(clanId, row);
    }

    @Override
    public InactivitySuccessionResponse configure(Long clanId, InactivitySuccessionRequest input) {
        Clan clan = lock(clanId);
        owner(clan);
        var row = policy(clanId);
        if ((row == null ? 0 : row.getVersion()) != input.expectedVersion()) { fail("VERSION_CONFLICT"); }
        var plan = plan(clanId);
        // Older clients can update an already accepted designation. New clients send the
        // recipient and terms together; both records are written under the same clan lock.
        if (input.candidateUserId() == null && (plan == null || plan.isRevoked() || !plan.getHolderUserId().equals(clan.getOwner().getId())
                || plan.getHolderVersion() != clan.getOwnershipVersion()
                || !Objects.equals(plan.getPrimaryAcceptedRevision(), plan.getRevision()))) {
            fail("INACTIVITY_ACCEPTED_PLAN_REQUIRED");
        }
        Long candidateId = input.candidateUserId() != null ? input.candidateUserId() : plan.getPrimaryUserId();
        if (candidateId.equals(clan.getOwner().getId())) { fail("CLAN_OWNER_SAME_USER"); }
        if (row == null) {
            row = new InactivitySuccession();
            row.setClanId(clanId);
            row.setVersion(1);
        }
        row.setOwnerId(clan.getOwner().getId());
        row.setOwnershipVersion(clan.getOwnershipVersion());
        row.setCandidateId(candidateId);
        lockParticipants(row);
        if (!eligible(row)) { fail("INACTIVITY_CANDIDATE_UNAVAILABLE"); }
        if (input.candidateUserId() != null) {
            if (plan == null) { plan = new SuccessionPlan(); }
            plan.setClanId(clanId);
            plan.setScopeKey("CLAN_OWNER");
            plan.setHolderUserId(row.getOwnerId());
            plan.setHolderVersion(row.getOwnershipVersion());
            plan.setRevision(plan.getRevision() + 1);
            plan.setPrimaryUserId(candidateId);
            plan.setBackupUserId(null);
            plan.setPrimaryAcceptedRevision(null);
            plan.setBackupAcceptedRevision(null);
            plan.setRevoked(false);
            plan = plans.saveAndFlush(plan);
            em.createQuery("update SuccessionRequest r set r.status='INVALIDATED', r.version=r.version+1 "
                    + "where r.clanId=:clan and r.scopeKey='CLAN_OWNER' "
                    + "and r.status in ('UNDER_REVIEW','OBJECTION_WINDOW','DISPUTED')")
                    .setParameter("clan", clanId).executeUpdate();
        }
        row.setPlanId(plan.getId());
        row.setPlanRevision(plan.getRevision());
        row.setInactiveDays(input.inactiveDays());
        row.setGraceDays(input.graceDays());
        row.setConfiguredAt(clock.instant());
        row.setLastActivityAt(clock.instant());
        row.setAcceptedAt(null);
        row.setWarningAt(null);
        row.setTransferAfter(null);
        row.setStatus("PENDING");
        row = policies.saveAndFlush(row);
        notice(row, "CONFIGURE");
        audit.append(new AuditEntry(caller.callerId(), "INACTIVITY_CONFIGURE", "CLAN", clanId,
                Map.of("inactiveDays", input.inactiveDays(), "graceDays", input.graceDays(), "candidateId", row.getCandidateId())));
        policies.flush();
        return response(clanId, row);
    }

    @Override
    public InactivitySuccessionResponse consent(Long clanId, InactivityConsentRequest input) {
        Clan clan = lock(clanId);
        caller.caller();
        var row = required(clanId, input.expectedVersion());
        if (!caller.callerId().equals(row.getCandidateId())) {
            throw new AccessDeniedException("Only nominee can consent");
        }
        var plan = plan(clanId);
        if (!current(clan, plan, row)) { fail("INACTIVITY_PLAN_CHANGED"); }
        if (!Set.of("PENDING", "ACTIVE", "WAITING").contains(row.getStatus())) { fail("INACTIVITY_NOT_ENABLED"); }
        lockParticipants(row);
        if (!eligible(row)) { fail("INACTIVITY_CANDIDATE_UNAVAILABLE"); }
        if (input.accept()) {
            if (!"PENDING".equals(row.getStatus())) { fail("INACTIVITY_ALREADY_ACCEPTED"); }
            plan.setPrimaryAcceptedRevision(plan.getRevision());
            plans.flush();
            row.setAcceptedAt(clock.instant());
            row.setLastActivityAt(clock.instant());
            row.setStatus("ACTIVE");
        } else {
            row.setAcceptedAt(null);
            row.setStatus("DISABLED");
        }
        row.setWarningAt(null);
        row.setTransferAfter(null);
        notice(row, input.accept() ? "ACCEPTED" : "DECLINED");
        audit.append(new AuditEntry(caller.callerId(), "INACTIVITY_CONSENT", "CLAN", clanId, Map.of("accepted", input.accept())));
        policies.flush();
        return response(clanId, row);
    }

    @Override
    public InactivitySuccessionResponse disable(Long clanId, long expectedVersion) {
        Clan clan = lock(clanId);
        owner(clan);
        var row = required(clanId, expectedVersion);
        if ("COMPLETED".equals(row.getStatus())) { fail("INACTIVITY_NOT_ENABLED"); }
        row.setStatus("DISABLED");
        row.setWarningAt(null);
        row.setTransferAfter(null);
        notice(row, "DISABLED");
        audit.append(new AuditEntry(caller.callerId(), "INACTIVITY_DISABLE", "CLAN", clanId, Map.of()));
        policies.flush();
        return response(clanId, row);
    }

    @Override
    public InactivitySuccessionResponse checkIn(Long clanId) {
        Clan clan = lock(clanId);
        owner(clan);
        var row = policy(clanId);
        var user = lockedUser(caller.callerId());
        user.setLastInteractiveAt(clock.instant());
        if (row != null && Set.of("ACTIVE", "WAITING").contains(row.getStatus())) {
            resetOnReturn(row);
        }
        em.flush();
        return response(clanId, row);
    }

    @Override
    public void evaluate(Long clanId) {
        Clan clan = lock(clanId);
        var row = policy(clanId);
        if (row == null || !Set.of("PENDING", "ACTIVE", "WAITING").contains(row.getStatus())) { return; }
        if (!current(clan, plan(clanId), row)) {
            row.setStatus("INVALIDATED");
            row.setTransferAfter(null);
            notice(row, "INVALIDATED");
            return;
        }
        lockParticipants(row);
        if (!eligible(row)) {
            row.setStatus("BLOCKED");
            row.setTransferAfter(null);
            notice(row, "BLOCKED");
            return;
        }
        resetOnReturn(row);
        if ("PENDING".equals(row.getStatus()) || row.getAcceptedAt() == null) { return; }
        Instant now = clock.instant();
        if ("ACTIVE".equals(row.getStatus()) && !now.isBefore(row.getLastActivityAt().plus(Duration.ofDays(row.getInactiveDays())))) {
            row.setStatus("WAITING");
            row.setWarningAt(now);
            row.setTransferAfter(now.plus(Duration.ofDays(row.getGraceDays())));
            notice(row, "WARNING");
            mail.sendInactivityWarning(users.findById(row.getOwnerId()).orElseThrow().getEmail(),
                    clan.getName(), row.getGraceDays());
        } else if ("WAITING".equals(row.getStatus()) && !now.isBefore(row.getTransferAfter())) {
            ownership.transfer(clan, row.getCandidateId(), row.getOwnerId(), null);
            row.setStatus("COMPLETED");
            notice(row, "COMPLETED");
            audit.append(new AuditEntry(row.getOwnerId(), "INACTIVITY_AUTO_TRANSFER", "CLAN", clanId,
                    Map.of("candidateId", row.getCandidateId(), "inactiveDays", row.getInactiveDays(), "graceDays", row.getGraceDays())));
        }
    }

    private InactivitySuccession required(Long clanId, long expectedVersion) {
        var row = policy(clanId);
        if (row == null || row.getVersion() != expectedVersion) { fail("VERSION_CONFLICT"); }
        return row;
    }

    private void notice(InactivitySuccession row, String action) {
        row.setNoticeSequence(row.getNoticeSequence() + 1);
        notices.write(row.getClanId(), "PLAN", row.getPlanId(), row.getNoticeSequence(),
                "INACTIVITY_" + action, Set.of(row.getOwnerId(), row.getCandidateId()), false);
    }

    private InactivitySuccessionResponse response(Long clanId, InactivitySuccession row) {
        var currentOwner = clans.findById(clanId).orElseThrow().getOwner();
        boolean canManage = currentOwner != null && currentOwner.getId().equals(caller.callerId());
        return row == null ? new InactivitySuccessionResponse(clanId, 0, null, null, canManage, null, null, "NONE", null, null, null, null)
                : new InactivitySuccessionResponse(clanId, row.getVersion(), row.getOwnerId(), row.getCandidateId(),
                        canManage,
                        row.getInactiveDays(), row.getGraceDays(), row.getStatus(), row.getLastActivityAt(),
                        row.getWarningAt(), row.getTransferAfter(), row.getAcceptedAt());
    }

    private void fail(String code) {
        throw new BusinessException(code, "Inactivity succession request could not be completed", HttpStatus.CONFLICT);
    }
}
