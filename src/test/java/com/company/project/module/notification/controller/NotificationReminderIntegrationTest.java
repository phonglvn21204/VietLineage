package com.company.project.module.notification.controller;

import com.company.project.module.event.entity.Event;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.location.entity.Location;
import com.company.project.module.location.enums.LocationVisibility;
import com.company.project.module.notification.NotificationIntegrationFixture;
import com.company.project.module.notification.enums.ReminderJobStatus;
import com.company.project.module.notification.enums.NotificationChannel;
import com.company.project.module.notification.entity.NotificationRule;
import com.company.project.module.notification.repository.NotificationDeliveryRepository;
import com.company.project.module.notification.support.EventReminderScheduler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Map;
import java.util.HashMap;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

class NotificationReminderIntegrationTest extends NotificationIntegrationFixture {
    @SpyBean private NotificationDeliveryRepository deliveryWrites;
    @Autowired private ApplicationContext context;

    @Test
    void utcDueTimeCommittedClaimsAndIdempotentDeliveryHaveNoPrivatePayload() throws Exception {
        ownerOnly();
        plan(due.minusSeconds(1));
        assertThat(ownJob().getDueAt()).isEqualTo(due);
        assertThat(ownClaims(due.minusSeconds(1))).isEmpty();
        var claim = ownClaims(due).get(0);
        assertThat(ownJob().getStatus()).isEqualTo(ReminderJobStatus.CLAIMED);
        assertThat(worker.deliver(claim, due)).isTrue();
        assertThat(worker.deliver(claim, due)).isFalse();
        assertThat(ownJob().getStatus()).isEqualTo(ReminderJobStatus.SENT);
        var inbox = send(owner, "GET", INBOX, null, 200);
        assertThat(inbox.at("/data/totalElements").longValue()).isEqualTo(1);
        assertThat(inbox.at("/data/content/0/eventId").longValue()).isEqualTo(reminderEvent.getId());
        assertThat(inbox.toString()).doesNotContain(PRIVATE_MARKER, "email", "phone", "claimToken", "leaseUntil");
        long notification = inbox.at("/data/content/0/id").longValue();
        send(reader, "POST", INBOX + "/" + notification + "/read", null, 404);
        send(owner, "POST", INBOX + "/" + notification + "/read", null, 204);
        send(owner, "POST", INBOX + "/" + notification + "/read", null, 204);
        assertThat(send(owner, "GET", INBOX, null, 200).at("/data/content/0/status").asText()).isEqualTo("READ");
        assertThat(context.getBeansOfType(EventReminderScheduler.class)).isEmpty();
    }

    @Test
    void preferenceIsSelfOnlyAndRecheckedAfterClaim() throws Exception {
        plan(due);
        var claim = ownClaims(due).get(0);
        send(owner, "PUT", INBOX + "/preferences/OTHER", Map.of("channel", "IN_APP", "enabled", false), 200);
        assertThat(worker.deliver(claim, due)).isFalse();
        assertThat(ownJob().getStatus()).isEqualTo(ReminderJobStatus.CANCELLED);
        assertThat(send(owner, "GET", INBOX, null, 200).at("/data/totalElements").longValue()).isZero();
        assertThat(send(reader, "GET", INBOX + "/preferences", null, 200).at("/data/3/enabled").booleanValue()).isTrue();
        send(owner, "GET", INBOX + "?userId=" + reader.getId(), null, 400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"EMAIL", "PUSH", "SMS"})
    void externalChannelsAreExplicitlyRejected(String channel) throws Exception {
        Map<String, Object> body = new HashMap<>(ruleBody(0, null, true));
        body.put("channel", channel);
        assertThat(send(owner, "POST", rulePath, body, 400).path("errorCode").asText())
                .isEqualTo("UNSUPPORTED_NOTIFICATION_CHANNEL");
        send(owner, "PUT", INBOX + "/preferences/OTHER", Map.of("channel", channel, "enabled", true), 400);
    }

    @Test
    void onlyPersistedOwnerMayManageRulesAndStaleVersionsDoNotMutate() throws Exception {
        send(reader, "GET", rulePath, null, 403);
        send(reader, "POST", rulePath, ruleBody(0, null, true), 403);
        send(newUser(), "PUT", rulePath + "/" + ruleId, ruleBody(0, 0L, false), 403);
        send(owner, "PUT", rulePath + "/" + ruleId, ruleBody(0, 0L, false), 200);
        send(owner, "PUT", rulePath + "/" + ruleId, ruleBody(0, 0L, true), 409);
        assertThat(rules.findById(ruleId).orElseThrow().getEnabled()).isFalse();
        assertThat(rules.findById(ruleId).orElseThrow().getVersion()).isEqualTo(1);
        send(owner, "POST", rulePath, ruleBody(1, null, true), 409);
    }

    @Test
    void explicitInAppReplacementDoesNotSilentlyRetainLegacyExternalChannel() throws Exception {
        tx(() -> rules.findById(ruleId).orElseThrow().setChannel(NotificationChannel.EMAIL));
        long version = rules.findById(ruleId).orElseThrow().getVersion();
        var changed = send(owner, "PUT", rulePath + "/" + ruleId, ruleBody(0, version, true), 200).path("data");
        assertThat(changed.path("channel").asText()).isEqualTo("IN_APP");
        assertThat(rules.findById(ruleId).orElseThrow().getChannel()).isEqualTo(NotificationChannel.IN_APP);
    }

    @Test
    void noOpRuleReplacementStillConsumesVersionAndDependencyBlocksDraftDelete() throws Exception {
        var r = send(owner, "PUT", rulePath + "/" + ruleId, ruleBody(0, 0L, true), 200).path("data");
        assertThat(r.path("version").longValue()).isEqualTo(1);
        Event draft = event(EventStatus.DRAFT);
        send(owner, "POST", path(draft) + "/notification-rules", ruleBody(0, null, false), 201);
        send(owner, "DELETE", path(draft) + "?expectedVersion=0", null, 409);
        tx(() -> rules.findByEventIdOrderById(draft.getId()).forEach(rule -> rule.setEnabled(false)));
    }

    @Test
    void ruleListOmitsAlreadyDispatchedRulesAndUpdateRequiresAnUnsentRule() throws Exception {
        assertThat(send(owner, "GET", rulePath, null, 200).at("/data").size()).isEqualTo(1);
        send(owner, "PUT", rulePath + "/999999", ruleBody(0, 0L, true), 404);
        long dispatchedId = rules.saveAndFlush(NotificationRule.builder().event(reminderEvent)
                .name("Already dispatched").channel(NotificationChannel.IN_APP).enabled(true)
                .triggerBeforeMinutes(0).dispatchKey("already-dispatched-001").dispatchAt(Instant.now())
                .dispatchEventVersion(0L).build()).getId();
        assertThat(send(owner, "GET", rulePath, null, 200).at("/data").size()).isEqualTo(1);
        send(owner, "PUT", rulePath + "/" + dispatchedId, ruleBody(0, 0L, true), 400);
    }

    @Test
    void cancellationAndRuleDisableInvalidateCommittedClaims() throws Exception {
        ownerOnly();
        plan(due);
        var claim = ownClaims(due).get(0);
        send(owner, "POST", path(reminderEvent) + "/cancel", Map.of("expectedVersion", 0), 200);
        assertThat(worker.deliver(claim, due)).isFalse();
        assertThat(ownJob().getStatus()).isEqualTo(ReminderJobStatus.CANCELLED);
        plan(due);
        assertThat(ownClaims(due)).isEmpty();
    }

    @Test
    void changedScheduleCancelsOldCapabilityAndReplansWithoutDuplicateJob() throws Exception {
        ownerOnly();
        plan(due);
        var claim = ownClaims(due).get(0);
        send(owner, "PATCH", path(reminderEvent), Map.of("expectedVersion", 0,
                "startTime", "2026-11-15T10:00:00"), 200);
        assertThat(worker.deliver(claim, due)).isFalse();
        long jobId = ownJob().getId();
        plan(due);
        assertThat(ownJob().getId()).isEqualTo(jobId);
        assertThat(ownJob().getDueAt()).isEqualTo(due.plusSeconds(3600));
        assertThat(ownClaims(due)).isEmpty();
        var next = ownClaims(due.plusSeconds(3600)).get(0);
        assertThat(worker.deliver(next, due.plusSeconds(3600))).isTrue();
        send(owner, "PATCH", path(reminderEvent), Map.of("expectedVersion", 1, "name", "Changed"), 200);
        plan(due.plusSeconds(3600));
        assertThat(ownClaims(due.plusSeconds(3600))).isEmpty();
        assertThat(jobs.findByRuleIdOrderById(ruleId)).hasSize(1);
    }

    @Test
    void expiredLeaseHasNewTokenAndStaleWorkerCannotFinalize() throws Exception {
        ownerOnly();
        plan(due);
        var first = ownClaims(due).get(0);
        var second = ownClaims(due.plusSeconds(61)).get(0);
        assertThat(second.token()).isNotEqualTo(first.token());
        assertThat(worker.deliver(first, due.plusSeconds(61))).isFalse();
        assertThat(worker.deliver(second, due.plusSeconds(61))).isTrue();
        assertThat(ownJob().getAttempts()).isEqualTo(2);
    }

    @ParameterizedTest
    @CsvSource({"1,true", "301,false"})
    void zeroLeadRuleToleratesPollingDelayButNotIndefiniteLateDelivery(int seconds, boolean expected) throws Exception {
        ownerOnly();
        var body = new HashMap<>(ruleBody(0, 0L, true));
        body.put("triggerBeforeMinutes", 0);
        send(owner, "PUT", rulePath + "/" + ruleId, body, 200);
        var start = due.plusSeconds(3600);
        plan(start.minusSeconds(1));
        var claim = ownClaims(start.plusSeconds(seconds)).get(0);
        assertThat(worker.deliver(claim, start.plusSeconds(seconds))).isEqualTo(expected);
        assertThat(ownJob().getStatus()).isEqualTo(expected ? ReminderJobStatus.SENT : ReminderJobStatus.CANCELLED);
    }

    @Test
    void failedDeliveryRollsBackNotificationAndRetriesWithBoundedBackoff() throws Exception {
        ownerOnly();
        plan(due);
        doThrow(new DataIntegrityViolationException("Synthetic failure")).when(deliveryWrites).saveAndFlush(any());
        var first = ownClaims(due).get(0);
        assertThat(worker.deliver(first, due)).isFalse();
        assertThat(ownJob().getStatus()).isEqualTo(ReminderJobStatus.PENDING);
        assertThat(ownJob().getNotification()).isNull();
        assertThat(ownClaims(due.plusSeconds(59))).isEmpty();
        var second = ownClaims(due.plusSeconds(60)).get(0);
        assertThat(worker.deliver(second, due.plusSeconds(60))).isFalse();
        var third = ownClaims(due.plusSeconds(180)).get(0);
        assertThat(worker.deliver(third, due.plusSeconds(180))).isFalse();
        assertThat(ownJob().getStatus()).isEqualTo(ReminderJobStatus.FAILED);
        assertThat(ownJob().getAttempts()).isEqualTo(3);
        assertThat(ownClaims(due.plusSeconds(500))).isEmpty();
        tx(() -> assertThat(em.createNativeQuery("select count(*) from notifications where user_id=:id")
                .setParameter("id", owner.getId()).getSingleResult()).isEqualTo(0L));
    }

    @Test
    void privacyHoldHidesInboxCountAndBlocksAnAlreadyClaimedReminder() throws Exception {
        plan(due);
        var claim = ownClaims(due).get(0);
        var request = privacyRequest();
        send(owner, "POST", privacyBase() + "/" + request.path("id").longValue() + "/process",
                privacyBody(request, false), 200);
        assertThat(worker.deliver(claim, due)).isFalse();
        assertThat(send(owner, "GET", INBOX, null, 200).at("/data/totalElements").longValue()).isZero();
        assertThat(send(reader, "GET", INBOX, null, 200).at("/data/totalElements").longValue()).isZero();
        send(owner, "GET", rulePath, null, 404);
    }

    @Test
    void retainedImportReferenceKeepsRemindersAtSourceAndStillRespectsPrivacy() throws Exception {
        Long destinationTree = newTree(newClan(newUser())).getId();
        tx(() -> {
            var historical = em.find(FamilyMember.class, member.getId());
            historical.setArchived(true);
            historical.setImportedToTreeId(destinationTree);
        });
        plan(due);
        for (var claim : worker.claim(due, 100)) worker.deliver(claim, due);
        var inbox = send(reader, "GET", INBOX, null, 200);
        assertThat(inbox.at("/data/totalElements").longValue()).isEqualTo(1);
        assertThat(inbox.at("/data/content/0/eventId").longValue()).isEqualTo(reminderEvent.getId());
        long notice = inbox.at("/data/content/0/id").longValue();
        tx(() -> em.find(FamilyMember.class, member.getId()).setErasurePending(true));
        assertThat(send(reader, "GET", INBOX, null, 200).at("/data/totalElements").longValue()).isZero();
        send(reader, "POST", INBOX + "/" + notice + "/read", null, 404);
    }

    @Test
    void deliveredNotificationIsHiddenAfterPrivacyHoldAndLocationRestriction() throws Exception {
        plan(due);
        for (var claim : worker.claim(due, 100)) {
            worker.deliver(claim, due);
        }
        var inbox = send(reader, "GET", INBOX, null, 200);
        assertThat(inbox.at("/data/totalElements").longValue()).isEqualTo(1);
        long id = inbox.at("/data/content/0/id").longValue();
        tx(() -> em.find(Location.class, location.getId()).setVisibility(LocationVisibility.PRIVATE));
        assertThat(send(reader, "GET", INBOX + "?size=1", null, 200).at("/data/totalElements").longValue()).isZero();
        send(reader, "POST", INBOX + "/" + id + "/read", null, 404);
        assertThat(send(owner, "GET", INBOX, null, 200).at("/data/totalElements").longValue()).isEqualTo(1);
        var request = privacyRequest();
        send(owner, "POST", privacyBase() + "/" + request.path("id").longValue() + "/process",
                privacyBody(request, false), 200);
        assertThat(send(owner, "GET", INBOX, null, 200).at("/data/totalElements").longValue()).isZero();
    }

    @Test
    void removedMembershipAndArchivedProfileCannotLeakToMemberInbox() throws Exception {
        plan(due);
        var claims = worker.claim(due, 100);
        tx(() -> memberships.findByUserIdAndClanId(reader.getId(), clan.getId()).orElseThrow()
                .setStatus(MembershipStatus.REMOVED));
        for (var claim : claims) {
            worker.deliver(claim, due);
        }
        assertThat(send(reader, "GET", INBOX, null, 200).at("/data/totalElements").longValue()).isZero();
        tx(() -> em.find(FamilyMember.class, member.getId()).setArchived(true));
        assertThat(send(owner, "GET", INBOX, null, 200).at("/data/totalElements").longValue()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"?page=-1", "?size=0", "?size=101", "?page=0&page=1", "?userId=1"})
    void inboxQueryDoesNotCoerceOrAllowCrossUserInput(String query) throws Exception {
        send(owner, "GET", INBOX + query, null, 400);
    }
}
