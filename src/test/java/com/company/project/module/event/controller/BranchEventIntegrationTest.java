package com.company.project.module.event.controller;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.MemberAccountLink;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.FamilyBranchRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.notification.repository.EventReminderJobRepository;
import com.company.project.module.notification.repository.NotificationRuleRepository;
import com.company.project.module.notification.service.ReminderWorker;
import com.company.project.module.notification.enums.ReminderJobStatus;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;

class BranchEventIntegrationTest extends EventIntegrationFixture {
    @Autowired FamilyBranchRepository branches;
    @Autowired FamilyRelationshipRepository relationships;
    @Autowired MemberAccountLinkRepository links;
    @Autowired NotificationRuleRepository rules;
    @Autowired EventReminderJobRepository jobs;
    @Autowired ReminderWorker worker;
    User head, outside, nestedUser;
    FamilyBranch branch;
    FamilyMember child, nested;
    MemberAccountLink readerLink;

    @BeforeEach
    void branchFixture() {
        head = newUser();
        outside = newUser();
        nestedUser = newUser();
        membership(head, clan, MembershipStatus.ACTIVE);
        membership(outside, clan, MembershipStatus.ACTIVE);
        membership(nestedUser, clan, MembershipStatus.ACTIVE);
        child = newMember(tree, "Branch member");
        nested = newMember(tree, "Nested member");
        edge(member, child);
        edge(child, nested);
        branch = branch(member, head);
        branch(nested, nestedUser);
        readerLink = link(reader, child);
        link(nestedUser, nested);
    }

    @Test
    void headCreatesPublishesAndManagesOnlyOwnBranchEvents() throws Exception {
        JsonNode created = create();
        long id = created.path("id").longValue();
        assertThat(created.path("branchId").longValue()).isEqualTo(branch.getId());
        send(head, "GET", base + "/" + id, null, 200);
        send(reader, "GET", base + "/" + id, null, 404);
        send(head, "POST", base, Map.of("name", "Clan-wide denied"), 403);
        send(nestedUser, "PATCH", base + "/" + id, Map.of("expectedVersion", 0, "name", "Denied"), 403);
        send(head, "POST", base + "/" + id + "/publish", Map.of("expectedVersion", 0), 200);
        send(reader, "GET", base + "/" + id, null, 200);
        send(outside, "GET", base + "/" + id, null, 404);
        send(nestedUser, "GET", base + "/" + id, null, 404);
        assertThat(ids(send(outside, "GET", base + "?branchId=" + branch.getId(), null, 200))).isEmpty();
        assertThat(ids(send(reader, "GET", base + "?branchId=" + branch.getId(), null, 200))).containsExactly(id);
        send(head, "PATCH", base + "/" + id, Map.of("expectedVersion", 1, "branchId", 999), 400);
        send(head, "POST", base + "/" + id + "/cancel", Map.of("expectedVersion", 1), 200);
    }

    @Test
    void crossBranchReferencesAndRevokedHeadGrantAreRejected() throws Exception {
        send(head, "POST", base, Map.of("name", "Wrong member", "branchId", branch.getId(), "relatedMemberId", nested.getId()), 403);
        long id = create().path("id").longValue();
        var current = branches.findById(branch.getId()).orElseThrow();
        current.setManagementEnabled(false);
        branches.saveAndFlush(current);
        send(head, "PATCH", base + "/" + id, Map.of("expectedVersion", 0, "name", "Denied"), 403);
        send(head, "POST", base + "/" + id + "/notification-rules", rule(0), 403);
        send(owner, "PATCH", base + "/" + id, Map.of("expectedVersion", 0, "name", "Owner manages"), 200);
    }

    @Test
    void remindersOnlyTargetConfirmedAccountsInExactBranch() throws Exception {
        long id = published();
        long ruleId = send(head, "POST", base + "/" + id + "/notification-rules", rule(1), 201).at("/data/id").longValue();
        Instant now = Instant.now();
        plan(now);
        assertThat(jobs.findByRuleIdOrderById(ruleId)).hasSize(1)
                .allSatisfy(job -> assertThat(job.getRecipient().getId()).isEqualTo(reader.getId()));
        send(outside, "GET", base + "/" + id + "/notification-rules", null, 404);
    }

    @Test
    void manualAnnouncementRetriesDoNotCreateAdditionalDeliveryAndInboxRechecksLink() throws Exception {
        long id = published();
        Map<String, Object> body = Map.of("expectedEventVersion", 1, "idempotencyKey", "branch-message-001");
        JsonNode first = send(head, "POST", base + "/" + id + "/announcements", body, 200).path("data");
        JsonNode retry = send(head, "POST", base + "/" + id + "/announcements", body, 200).path("data");
        assertThat(retry.path("notificationRuleId")).isEqualTo(first.path("notificationRuleId"));
        send(head, "POST", base + "/" + id + "/announcements",
                Map.of("expectedEventVersion", 0, "idempotencyKey", "branch-message-001"), 409);
        long ruleId = first.path("notificationRuleId").longValue();
        Instant now = Instant.now().plusSeconds(1);
        plan(now);
        var row = jobs.findByRuleIdOrderById(ruleId).get(0);
        var claim = worker.claim(now, 100).stream().filter(c -> c.jobId().equals(row.getId())).findFirst().orElseThrow();
        assertThat(worker.deliver(claim, now)).isTrue();
        assertThat(worker.deliver(claim, now)).isFalse();
        assertThat(jobs.findByRuleIdOrderById(ruleId)).hasSize(1);
        assertThat(jobs.findById(row.getId()).orElseThrow().getStatus()).isEqualTo(ReminderJobStatus.SENT);
        JsonNode inbox = send(reader, "GET", "/api/v1/notifications", null, 200);
        assertThat(inbox.at("/data/totalElements").longValue()).isEqualTo(1);
        long notificationId = inbox.at("/data/content/0/id").longValue();
        send(reader, "POST", "/api/v1/notifications/" + notificationId + "/read", null, 204);
        revokeLink();
        assertThat(send(reader, "GET", "/api/v1/notifications", null, 200).at("/data/totalElements").longValue()).isZero();
        send(reader, "POST", "/api/v1/notifications/" + notificationId + "/read", null, 404);
        send(reader, "GET", base + "/" + id, null, 404);
        assertThat(jobs.inbox(reader.getId(), java.util.List.of(0L), org.springframework.data.domain.PageRequest.of(0, 20)).getTotalElements()).isZero();
    }

    @Test
    void announcementsRequirePublishedEventsWithAnExactVersion() throws Exception {
        long draftId = create().path("id").longValue();
        send(head, "POST", base + "/" + draftId + "/announcements",
                Map.of("expectedEventVersion", 0, "idempotencyKey", "draft-event-001"), 409);

        long publishedId = published();
        send(head, "POST", base + "/" + publishedId + "/announcements",
                Map.of("expectedEventVersion", 0, "idempotencyKey", "stale-event-001"), 409);
    }

    @Test
    void clanWideAnnouncementRequiresClanManagementAndTargetsEligibleMembers() throws Exception {
        String start = LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(1)
                .withSecond(1).withNano(0).toString();
        long id = send(owner, "POST", base, Map.of("name", "Clan-wide event", "type", "OTHER", "startTime", start),
                201).at("/data/id").longValue();
        String eventPath = base + "/" + id;
        send(owner, "POST", eventPath + "/publish", Map.of("expectedVersion", 0), 200);
        send(nestedUser, "PUT", "/api/v1/notifications/preferences/OTHER",
                Map.of("channel", "IN_APP", "enabled", false), 200);

        String announcementPath = eventPath + "/announcements";
        Map<String, Object> body = Map.of("expectedEventVersion", 1, "idempotencyKey", "whole-clan-01");
        send(head, "POST", announcementPath, body, 403);
        long ruleId = send(owner, "POST", announcementPath, body, 200).at("/data/notificationRuleId").longValue();
        assertThat(send(owner, "POST", announcementPath, body, 200).at("/data/notificationRuleId").longValue())
                .isEqualTo(ruleId);

        var queuedJobs = jobs.findByRuleIdOrderById(ruleId);
        assertThat(queuedJobs).extracting(job -> job.getRecipient().getId())
                .containsExactlyInAnyOrder(owner.getId(), reader.getId(), head.getId(), outside.getId());
        Long outsideJobId = queuedJobs.stream().filter(job -> job.getRecipient().getId().equals(outside.getId()))
                .findFirst().orElseThrow().getId();
        Instant now = Instant.now().plusSeconds(1);
        var claim = worker.claim(now, 100).stream().filter(candidate -> candidate.jobId().equals(outsideJobId))
                .findFirst().orElseThrow();
        assertThat(worker.deliver(claim, now)).isTrue();
        assertThat(send(outside, "GET", "/api/v1/notifications", null, 200).at("/data/totalElements").longValue())
                .isEqualTo(1);
    }

    @Test
    void revokedRecipientAfterClaimReceivesNothing() throws Exception {
        long id = published();
        long ruleId = send(head, "POST", base + "/" + id + "/announcements",
                Map.of("expectedEventVersion", 1, "idempotencyKey", "branch-revoke-001"), 200)
                .at("/data/notificationRuleId").longValue();
        Instant now = Instant.now().plusSeconds(1);
        plan(now);
        Long jobId = jobs.findByRuleIdOrderById(ruleId).get(0).getId();
        var claim = worker.claim(now, 100).stream().filter(c -> c.jobId().equals(jobId)).findFirst().orElseThrow();
        revokeLink();
        assertThat(worker.deliver(claim, now)).isFalse();
        assertThat(jobs.findById(jobId).orElseThrow().getStatus()).isEqualTo(ReminderJobStatus.CANCELLED);
    }

    @Test
    void changedEventInvalidatesQueuedAnnouncement() throws Exception {
        long id = published();
        long ruleId = send(head, "POST", base + "/" + id + "/announcements",
                Map.of("expectedEventVersion", 1, "idempotencyKey", "branch-version-001"), 200)
                .at("/data/notificationRuleId").longValue();
        Instant now = Instant.now().plusSeconds(1);
        plan(now);
        send(head, "PATCH", base + "/" + id, Map.of("expectedVersion", 1, "name", "Changed"), 200);
        var jobId = jobs.findByRuleIdOrderById(ruleId).get(0).getId();
        var claim = worker.claim(now, 100).stream().filter(c -> c.jobId().equals(jobId)).findFirst().orElseThrow();
        assertThat(worker.deliver(claim, now)).isFalse();
        assertThat(jobs.findByRuleIdOrderById(ruleId)).allSatisfy(j -> assertThat(j.getStatus()).isEqualTo(ReminderJobStatus.CANCELLED));
    }

    private JsonNode create() throws Exception {
        return send(head, "POST", base, Map.of("name", "Branch event", "branchId", branch.getId(),
                "startTime", LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(1)
                        .withSecond(1).withNano(0).toString()), 201).path("data");
    }

    private long published() throws Exception {
        long id = create().path("id").longValue();
        send(head, "POST", base + "/" + id + "/publish", Map.of("expectedVersion", 0), 200);
        return id;
    }

    private Map<String, Object> rule(long version) {
        return Map.of("name", "Branch reminder", "triggerBeforeMinutes", 60, "channel", "IN_APP",
                "enabled", true, "expectedEventVersion", version);
    }

    private void plan(Instant now) {
        long cursor = 0;
        do {
            cursor = worker.planBatch(cursor, now);
        } while (cursor != 0);
    }

    private void revokeLink() {
        var link = links.findById(readerLink.getId()).orElseThrow();
        link.setStatus(AccountLinkStatus.REVOKED);
        link.setConfirmedMember(null);
        link.setConfirmedUser(null);
        links.saveAndFlush(link);
    }

    private MemberAccountLink link(User user, FamilyMember profile) {
        return links.saveAndFlush(MemberAccountLink.builder().familyTree(tree).member(profile).targetUser(user)
                .proposedBy(owner).confirmedUser(user).confirmedMember(profile).status(AccountLinkStatus.CONFIRMED).build());
    }

    private FamilyBranch branch(FamilyMember root, User user) {
        FamilyBranch row = new FamilyBranch();
        row.setName("Branch");
        row.setTree(tree);
        row.setRootMember(root);
        row.setHeadUser(user);
        row.setManagementEnabled(true);
        return branches.saveAndFlush(row);
    }

    private void edge(FamilyMember parent, FamilyMember descendant) {
        relationships.saveAndFlush(FamilyRelationship.builder().familyTree(tree).fromMember(parent).toMember(descendant)
                .relationshipType(RelationshipType.PARENT_CHILD).parentageKind(ParentageKind.ADOPTIVE)
                .parentRole(ParentRole.UNSPECIFIED).canonicalKey("fixture-" + UUID.randomUUID()).episode(UUID.randomUUID().toString())
                .sourceNote("Synthetic").status(RelationshipStatus.ACCEPTED).build());
    }
}
