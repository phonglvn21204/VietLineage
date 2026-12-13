package com.company.project.module.notification.service.impl;

import com.company.project.common.exception.BusinessException;
import com.company.project.module.event.entity.Event;
import com.company.project.module.familytree.support.BranchAccess;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.event.support.EventValidation;
import com.company.project.module.notification.entity.EventReminderJob;
import com.company.project.module.notification.entity.Notification;
import com.company.project.module.notification.entity.NotificationDelivery;
import com.company.project.module.notification.entity.NotificationRule;
import com.company.project.module.notification.enums.NotificationChannel;
import com.company.project.module.notification.enums.NotificationStatus;
import com.company.project.module.notification.enums.ReminderJobStatus;
import com.company.project.module.notification.model.ReminderClaim;
import com.company.project.module.notification.repository.EventReminderJobRepository;
import com.company.project.module.notification.repository.NotificationDeliveryRepository;
import com.company.project.module.notification.repository.NotificationPreferenceRepository;
import com.company.project.module.notification.repository.NotificationRepository;
import com.company.project.module.notification.repository.NotificationRuleRepository;
import com.company.project.module.notification.service.ReminderWorker;
import com.company.project.module.notification.support.ReminderEventGuard;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
class ReminderWorkerImpl implements ReminderWorker {
    private static final ZoneId ZONE = ZoneId.of(EventValidation.TIME_ZONE);
    private final NotificationRuleRepository rules;
    private final BranchAccess branches;
    private final EventReminderJobRepository jobs;
    private final NotificationPreferenceRepository preferences;
    private final NotificationRepository notifications;
    private final NotificationDeliveryRepository deliveries;
    private final EventRepository events;
    private final ReminderEventGuard guard;
    private final UserRepository users;
    private final EntityManager em;
    private final PlatformTransactionManager transactions;

    @Override
    public long planBatch(long afterRuleId, Instant now) {
        if (afterRuleId < 0 || now == null) {
            throw new IllegalArgumentException("Invalid planning boundary");
        }
        List<Long> ids = rules.batchIds(afterRuleId);
        for (Long id : ids) {
            transaction().executeWithoutResult(status -> planRule(id, now));
        }
        return ids.isEmpty() ? 0 : ids.get(ids.size() - 1);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void queueAnnouncement(Long ruleId, Instant now) {
        planRule(ruleId, now);
    }

    private void planRule(Long id, Instant now) {
        Event event = lockedEvent(id);
        NotificationRule rule = rules.findById(id).orElse(null);
        Map<Long, EventReminderJob> existing = new HashMap<>();
        for (Long jobId : jobs.lockRuleJobIds(id)) {
            EventReminderJob job = jobs.findById(jobId).orElseThrow();
            existing.put(job.getRecipient().getId(), job);
        }
        if (!ready(event, rule, now)) {
            existing.values().forEach(this::cancel);
            jobs.flush();
            return;
        }
        Instant due = rule.getDispatchAt() != null ? rule.getDispatchAt()
                : event.getStartTime().atZone(ZONE).toInstant().minusSeconds(rule.getTriggerBeforeMinutes() * 60L);
        List<Long> recipients = event.getBranch() == null ? jobs.recipients(event.getClan().getId())
                : jobs.branchCandidates(event.getBranch().getTree().getId(), event.getClan().getId());
        for (Long recipient : recipients) {
            EventReminderJob job = existing.remove(recipient);
            if (!allowed(event, recipient) || !enabled(recipient, event)) {
                if (job != null) {
                    cancel(job);
                }
                continue;
            }
            if (job == null) {
                jobs.save(EventReminderJob.builder().rule(rule).recipient(users.getReferenceById(recipient))
                        .eventVersion(event.getVersion()).ruleVersion(rule.getVersion())
                        .dueAt(due).availableAt(due).build());
            } else if (job.getStatus() != ReminderJobStatus.SENT
                    && (job.getEventVersion() != event.getVersion() || job.getRuleVersion() != rule.getVersion()
                        || job.getStatus() == ReminderJobStatus.CANCELLED)) {
                job.setEventVersion(event.getVersion());
                job.setRuleVersion(rule.getVersion());
                job.setDueAt(due);
                job.setAvailableAt(due);
                job.setAttempts(0);
                release(job, ReminderJobStatus.PENDING);
            }
        }
        existing.values().forEach(this::cancel);
        jobs.flush();
    }

    @Override
    public List<ReminderClaim> claim(Instant now, int size) {
        if (now == null || size < 1 || size > 100) {
            throw new IllegalArgumentException("Invalid claim boundary");
        }
        return transaction().execute(status -> {
            List<ReminderClaim> result = new ArrayList<>();
            // Scalar FOR UPDATE precedes hydration; the reservation commits on returning.
            for (Long id : jobs.claimIds(now, size)) {
                EventReminderJob job = jobs.findById(id).orElseThrow();
                if (job.getAttempts() >= 3) {
                    release(job, ReminderJobStatus.FAILED);
                    continue;
                }
                String token = UUID.randomUUID().toString();
                job.setStatus(ReminderJobStatus.CLAIMED);
                job.setClaimToken(token);
                job.setLeaseUntil(now.plusSeconds(60));
                job.setAttempts(job.getAttempts() + 1);
                result.add(new ReminderClaim(id, token));
            }
            jobs.flush();
            return List.copyOf(result);
        });
    }

    @Override
    public boolean deliver(ReminderClaim claim, Instant now) {
        if (claim == null || claim.jobId() == null || claim.token() == null || now == null) {
            throw new IllegalArgumentException("Invalid delivery capability");
        }
        try {
            return Boolean.TRUE.equals(transaction().execute(status -> deliverInTransaction(claim, now)));
        } catch (RuntimeException failure) {
            // No exception messages, source content or tokens in logs. DB failures are not fake HTTP conflicts.
            log.warn("IN_APP delivery rolled back: type={}", failure.getClass().getSimpleName());
            transaction().executeWithoutResult(status -> jobs.locked(claim.jobId()).ifPresent(job -> {
                if (owns(job, claim)) {
                    job.setAvailableAt(now.plusSeconds(60L * job.getAttempts()));
                    release(job, job.getAttempts() >= 3 ? ReminderJobStatus.FAILED : ReminderJobStatus.PENDING);
                    jobs.flush();
                }
            }));
            return false;
        }
    }

    private boolean deliverInTransaction(ReminderClaim claim, Instant now) {
        Long ruleId = jobs.ruleId(claim.jobId()).orElse(null);
        Event event = ruleId == null ? null : lockedEvent(ruleId);
        NotificationRule rule = ruleId == null ? null : rules.findById(ruleId).orElse(null);
        EventReminderJob job = jobs.locked(claim.jobId()).orElse(null);
        if (job == null || !owns(job, claim) || !job.getLeaseUntil().isAfter(now)
                || job.getDueAt().isAfter(now) || job.getAvailableAt().isAfter(now)) {
            return false;
        }
        if (!ready(event, rule, now) || job.getEventVersion() != event.getVersion()
                || job.getRuleVersion() != rule.getVersion()) {
            cancel(job);
            return false;
        }
        Long recipientId = job.getRecipient().getId();
        User recipient = users.findByIdAndStatus(recipientId, UserStatus.ACTIVE).orElse(null);
        // Membership updates take this same DB row lock, even if their service uses a normal UPDATE.
        em.createNativeQuery("select id from clan_memberships where user_id=:userId and clan_id=:clanId for update")
                .setParameter("userId", recipientId).setParameter("clanId", event.getClan().getId()).getResultList();
        if (recipient == null || !allowed(event, recipientId) || !enabled(recipientId, event)) {
            cancel(job);
            return false;
        }
        Notification notification = notifications.saveAndFlush(Notification.builder().user(recipient)
                .title(rule.getDispatchAt() == null ? "Event reminder" : "Event announcement")
                .content("Open the event for current details.")
                .type(rule.getDispatchAt() == null ? "EVENT_REMINDER" : "EVENT_ANNOUNCEMENT").status(NotificationStatus.SENT).build());
        deliveries.saveAndFlush(NotificationDelivery.builder().notification(notification)
                .channel(NotificationChannel.IN_APP).status(NotificationStatus.SENT)
                .sentAt(LocalDateTime.ofInstant(now, ZONE)).build());
        job.setNotification(notification);
        release(job, ReminderJobStatus.SENT);
        jobs.flush();
        return true;
    }

    private Event lockedEvent(Long ruleId) {
        List<Object[]> context = rules.eventContext(ruleId);
        if (context.isEmpty()) {
            return null;
        }
        try {
            return guard.lock((Long) context.get(0)[0], (Long) context.get(0)[1]);
        } catch (BusinessException hidden) {
            return null;
        }
    }

    private boolean ready(Event event, NotificationRule rule, Instant now) {
        if (event == null || rule == null || !Boolean.TRUE.equals(rule.getEnabled())
                || rule.getChannel() != NotificationChannel.IN_APP || rule.getTriggerBeforeMinutes() == null
                || rule.getTriggerBeforeMinutes() < 0 || rule.getTriggerBeforeMinutes() > 43200
                || event.getStatus() != EventStatus.PUBLISHED || event.getStartTime() == null) {
            return false;
        }
        if (event.getBranch() != null && !branches.active(event.getBranch())) {
            return false;
        }
        if (rule.getDispatchAt() != null) {
            return Objects.equals(rule.getDispatchEventVersion(), event.getVersion())
                    && !rule.getDispatchAt().plusSeconds(86400).isBefore(now)
                    && (event.getEndTime() == null || event.getEndTime().atZone(ZONE).toInstant().isAfter(now));
        }
        Instant start = event.getStartTime().atZone(ZONE).toInstant();
        // A polling worker cannot hit the exact start instant; only zero-lead rules get bounded grace.
        Instant expires = rule.getTriggerBeforeMinutes() == 0 ? start.plusSeconds(300) : start;
        return !expires.isBefore(now) && (event.getEndTime() == null
                || event.getEndTime().atZone(ZONE).toInstant().isAfter(now));
    }

    private boolean allowed(Event event, Long recipient) {
        List<Long> scope = event.getBranch() == null ? List.of(0L) : branches.audienceBranches(recipient);
        if (event.getBranch() != null && !scope.contains(event.getBranch().getId())) {
            return false;
        }
        boolean owner = event.getClan().getOwner() != null && recipient.equals(event.getClan().getOwner().getId());
        return event.getClan().getOwner() != null && (owner || !em.createNativeQuery(
                "select id from clan_memberships where user_id=:userId and clan_id=:clanId and status='ACTIVE'")
                .setParameter("userId", recipient).setParameter("clanId", event.getClan().getId()).getResultList().isEmpty())
                && events.findVisibleById(event.getClan().getId(), event.getId(), owner, scope, List.of(0L)).isPresent();
    }

    private boolean enabled(Long recipient, Event event) {
        return preferences.findByUserIdAndEventTypeAndChannel(recipient, event.getType().name(), NotificationChannel.IN_APP)
                .map(p -> Boolean.TRUE.equals(p.getEnabled())).orElse(true);
    }

    private boolean owns(EventReminderJob job, ReminderClaim claim) {
        return job.getStatus() == ReminderJobStatus.CLAIMED && Objects.equals(job.getClaimToken(), claim.token());
    }

    private void cancel(EventReminderJob job) {
        if (job.getStatus() != ReminderJobStatus.SENT) {
            release(job, ReminderJobStatus.CANCELLED);
        }
    }

    private void release(EventReminderJob job, ReminderJobStatus status) {
        job.setStatus(status);
        job.setClaimToken(null);
        job.setLeaseUntil(null);
    }

    private TransactionTemplate transaction() {
        TransactionTemplate template = new TransactionTemplate(transactions);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }
}
