package com.company.project.module.notification.service.impl;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.familytree.support.BranchAccess;
import com.company.project.module.notification.entity.EventReminderJob;
import com.company.project.module.notification.entity.NotificationRule;
import com.company.project.module.notification.enums.NotificationChannel;
import com.company.project.module.notification.enums.ReminderJobStatus;
import com.company.project.module.notification.model.ReminderClaim;
import com.company.project.module.notification.repository.EventReminderJobRepository;
import com.company.project.module.notification.repository.NotificationDeliveryRepository;
import com.company.project.module.notification.repository.NotificationPreferenceRepository;
import com.company.project.module.notification.repository.NotificationRepository;
import com.company.project.module.notification.repository.NotificationRuleRepository;
import com.company.project.module.notification.support.ReminderEventGuard;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReminderDeliveryBoundaryTest {
    private final NotificationRuleRepository rules = mock(NotificationRuleRepository.class);
    private final BranchAccess branches = mock(BranchAccess.class);
    private final EventReminderJobRepository jobs = mock(EventReminderJobRepository.class);
    private final NotificationPreferenceRepository preferences = mock(NotificationPreferenceRepository.class);
    private final NotificationRepository notifications = mock(NotificationRepository.class);
    private final NotificationDeliveryRepository deliveries = mock(NotificationDeliveryRepository.class);
    private final EventRepository events = mock(EventRepository.class);
    private final ReminderEventGuard guard = mock(ReminderEventGuard.class);
    private final UserRepository users = mock(UserRepository.class);
    private final EntityManager em = mock(EntityManager.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final ReminderWorkerImpl worker = new ReminderWorkerImpl(rules, branches, jobs, preferences, notifications,
            deliveries, events, guard, users, em, transactions);
    private final Instant now = Instant.parse("2026-12-01T03:00:00Z");
    private final ReminderClaim claim = new ReminderClaim(30L, "synthetic-capability");
    private Event event;
    private NotificationRule rule;
    private EventReminderJob job;

    @BeforeEach
    void setup() {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        var recipient = User.builder().id(1L).build();
        var clan = Clan.builder().id(10L).owner(recipient).build();
        event = Event.builder().id(20L).clan(clan).version(2).type(EventType.OTHER).status(EventStatus.PUBLISHED)
                .startTime(LocalDateTime.ofInstant(now.plusSeconds(3600), ZoneId.of("Asia/Ho_Chi_Minh"))).build();
        rule = NotificationRule.builder().id(25L).event(event).version(3).enabled(true)
                .channel(NotificationChannel.IN_APP).triggerBeforeMinutes(60).build();
        job = EventReminderJob.builder().id(30L).rule(rule).recipient(recipient).eventVersion(2).ruleVersion(3)
                .dueAt(now).availableAt(now).status(ReminderJobStatus.CLAIMED).attempts(1)
                .claimToken(claim.token()).leaseUntil(now.plusSeconds(60)).build();
        when(jobs.ruleId(30L)).thenReturn(Optional.of(25L));
        when(rules.eventContext(25L)).thenReturn(List.<Object[]>of(new Object[] {10L, 20L}));
        when(guard.lock(10L, 20L)).thenReturn(event);
        when(rules.findById(25L)).thenReturn(Optional.of(rule));
        when(jobs.locked(30L)).thenReturn(Optional.of(job));
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-job", "state", "token", "expired", "due", "available"})
    void aDeliveryRequiresItsExactLiveClaimAndDueWindow(String defect) {
        switch (defect) {
            case "no-job" -> when(jobs.locked(30L)).thenReturn(Optional.empty());
            case "state" -> job.setStatus(ReminderJobStatus.PENDING);
            case "token" -> job.setClaimToken("newer-capability");
            case "expired" -> job.setLeaseUntil(now);
            case "due" -> job.setDueAt(now.plusSeconds(1));
            case "available" -> job.setAvailableAt(now.plusSeconds(1));
            default -> throw new IllegalArgumentException(defect);
        }
        assertThat(worker.deliver(claim, now)).isFalse();
        verify(notifications, never()).saveAndFlush(any());
        verify(deliveries, never()).saveAndFlush(any());
        verify(jobs, never()).flush();
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-context", "no-rule", "disabled", "unspecified-enabled", "email", "no-lead", "negative-lead",
            "excessive-lead", "draft", "no-start", "past-start", "ended", "event-version", "rule-version"})
    void obsoleteOrInvalidEventRulesCancelTheOwnedJobWithoutSending(String defect) {
        switch (defect) {
            case "no-context" -> when(rules.eventContext(25L)).thenReturn(List.of());
            case "no-rule" -> when(rules.findById(25L)).thenReturn(Optional.empty());
            case "disabled" -> rule.setEnabled(false);
            case "unspecified-enabled" -> rule.setEnabled(null);
            case "email" -> rule.setChannel(NotificationChannel.EMAIL);
            case "no-lead" -> rule.setTriggerBeforeMinutes(null);
            case "negative-lead" -> rule.setTriggerBeforeMinutes(-1);
            case "excessive-lead" -> rule.setTriggerBeforeMinutes(43201);
            case "draft" -> event.setStatus(EventStatus.DRAFT);
            case "no-start" -> event.setStartTime(null);
            case "past-start" -> event.setStartTime(LocalDateTime.ofInstant(now.minusSeconds(1), ZoneId.of("Asia/Ho_Chi_Minh")));
            case "ended" -> event.setEndTime(LocalDateTime.ofInstant(now, ZoneId.of("Asia/Ho_Chi_Minh")));
            case "event-version" -> event.setVersion(3);
            case "rule-version" -> rule.setVersion(4);
            default -> throw new IllegalArgumentException(defect);
        }
        assertThat(worker.deliver(claim, now)).isFalse();
        assertThat(job.getStatus()).isEqualTo(ReminderJobStatus.CANCELLED);
        assertThat(job.getClaimToken()).isNull();
        assertThat(job.getLeaseUntil()).isNull();
        verify(notifications, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @CsvSource({"0,PENDING,1", "2,PENDING,3", "3,FAILED,3"})
    void claimingHonorsTheAttemptBudgetAndGrantsANewBoundedCapability(int attempts, ReminderJobStatus expected, int after) {
        job.setStatus(ReminderJobStatus.PENDING);
        job.setAttempts(attempts);
        job.setClaimToken(null);
        job.setLeaseUntil(null);
        when(jobs.claimIds(now, 10)).thenReturn(List.of(30L));
        when(jobs.findById(30L)).thenReturn(Optional.of(job));
        var claims = worker.claim(now, 10);
        assertThat(job.getAttempts()).isEqualTo(after);
        if (expected == ReminderJobStatus.FAILED) {
            assertThat(claims).isEmpty();
            assertThat(job.getStatus()).isEqualTo(ReminderJobStatus.FAILED);
            assertThat(job.getClaimToken()).isNull();
        } else {
            assertThat(claims).singleElement().satisfies(value -> {
                assertThat(value.jobId()).isEqualTo(30L);
                assertThat(value.token()).isNotBlank().isEqualTo(job.getClaimToken());
            });
            assertThat(job.getStatus()).isEqualTo(ReminderJobStatus.CLAIMED);
            assertThat(job.getLeaseUntil()).isEqualTo(now.plusSeconds(60));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"event-version", "rule-version", "cancelled"})
    void replanningReopensStaleUnsentJobsAndResetsTheirAttemptBudget(String defect) {
        job.setStatus(defect.equals("cancelled") ? ReminderJobStatus.CANCELLED : ReminderJobStatus.PENDING);
        job.setClaimToken(null);
        job.setLeaseUntil(null);
        job.setAttempts(3);
        if (defect.equals("event-version")) {
            job.setEventVersion(1);
        } else if (defect.equals("rule-version")) {
            job.setRuleVersion(2);
        }
        planFixture();
        when(events.findVisibleById(10L, 20L, true, List.of(0L), List.of(0L))).thenReturn(Optional.of(event));
        assertThat(worker.planBatch(0, now)).isEqualTo(25);
        assertThat(job.getStatus()).isEqualTo(ReminderJobStatus.PENDING);
        assertThat(job.getAttempts()).isZero();
        assertThat(job.getEventVersion()).isEqualTo(2);
        assertThat(job.getRuleVersion()).isEqualTo(3);
        assertThat(job.getDueAt()).isEqualTo(now);
        verify(jobs, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"sent", "unchanged"})
    void replanningPreservesSentJobsAndCurrentUnsentRetryState(String status) {
        job.setStatus(status.equals("sent") ? ReminderJobStatus.SENT : ReminderJobStatus.PENDING);
        job.setAttempts(2);
        job.setAvailableAt(now.plusSeconds(120));
        job.setClaimToken(null);
        job.setLeaseUntil(null);
        planFixture();
        when(events.findVisibleById(10L, 20L, true, List.of(0L), List.of(0L))).thenReturn(Optional.of(event));
        worker.planBatch(0, now);
        assertThat(job.getStatus()).isEqualTo(status.equals("sent") ? ReminderJobStatus.SENT : ReminderJobStatus.PENDING);
        assertThat(job.getAttempts()).isEqualTo(2);
        assertThat(job.getAvailableAt()).isEqualTo(now.plusSeconds(120));
        verify(jobs, never()).save(any());
    }

    @ParameterizedTest
    @CsvSource({"false,false,CANCELLED", "true,false,SENT", "false,true,CANCELLED"})
    void anInvisibleEventOrOrphanedJobCannotBeReactivated(boolean sent, boolean noOwner, ReminderJobStatus expected) {
        job.setStatus(sent ? ReminderJobStatus.SENT : ReminderJobStatus.PENDING);
        job.setClaimToken(null);
        job.setLeaseUntil(null);
        planFixture();
        if (noOwner) {
            event.getClan().setOwner(null);
        }
        worker.planBatch(0, now);
        assertThat(job.getStatus()).isEqualTo(expected);
        verify(jobs, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"planning-negative", "planning-null", "claim-null", "claim-zero", "claim-large", "delivery-null",
            "delivery-id", "delivery-token", "delivery-time"})
    void invalidBatchBoundariesCannotReachAnyRepository(String defect) {
        assertThatThrownBy(() -> {
            switch (defect) {
                case "planning-negative" -> worker.planBatch(-1, now);
                case "planning-null" -> worker.planBatch(0, null);
                case "claim-null" -> worker.claim(null, 10);
                case "claim-zero" -> worker.claim(now, 0);
                case "claim-large" -> worker.claim(now, 101);
                case "delivery-null" -> worker.deliver(null, now);
                case "delivery-id" -> worker.deliver(new ReminderClaim(null, "token"), now);
                case "delivery-token" -> worker.deliver(new ReminderClaim(30L, null), now);
                case "delivery-time" -> worker.deliver(claim, null);
                default -> throw new IllegalStateException(defect);
            }
        }).isInstanceOf(IllegalArgumentException.class);
        verify(transactions, never()).getTransaction(any());
        verify(jobs, never()).flush();
    }

    @Test
    void aMissingRuleCannotCauseDeliveryOfAClaimedJob() {
        when(jobs.ruleId(30L)).thenReturn(Optional.empty());
        assertThat(worker.deliver(claim, now)).isFalse();
        assertThat(job.getStatus()).isEqualTo(ReminderJobStatus.CANCELLED);
        verify(notifications, never()).saveAndFlush(any());
    }

    private void planFixture() {
        when(rules.batchIds(0)).thenReturn(List.of(25L));
        when(jobs.lockRuleJobIds(25L)).thenReturn(List.of(30L));
        when(jobs.findById(30L)).thenReturn(Optional.of(job));
        when(jobs.recipients(10L)).thenReturn(List.of(1L));
    }
}
