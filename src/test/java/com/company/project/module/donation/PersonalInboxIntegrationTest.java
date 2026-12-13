package com.company.project.module.donation;

import com.company.project.module.clan.entity.SuccessionNotice;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.notification.entity.EventReminderJob;
import com.company.project.module.notification.entity.Notification;
import com.company.project.module.notification.entity.NotificationRule;
import com.company.project.module.notification.enums.NotificationChannel;
import com.company.project.module.notification.enums.NotificationStatus;
import com.company.project.module.notification.enums.ReminderJobStatus;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class PersonalInboxIntegrationTest extends DonationFinancialFixture {
    private static final String INBOX = "/api/v1/notifications/inbox";

    @Test
    void globalPaginationCountsAndReadsCoverAllThreeSourcesWithLiveAcl() throws Exception {
        received(100); // publication + confirmed receipt to reader
        var event = event(EventStatus.PUBLISHED);
        event.setName("Family gathering");
        events.saveAndFlush(event);
        tx(() -> {
            var rule = NotificationRule.builder().event(event).name("Reminder").channel(NotificationChannel.IN_APP).enabled(true).build();
            em.persist(rule);
            var reminder = Notification.builder().user(reader).title("Reminder").content("Reminder").type("EVENT_REMINDER").status(NotificationStatus.SENT).build();
            em.persist(reminder);
            em.persist(EventReminderJob.builder().rule(rule).recipient(reader).notification(reminder).status(ReminderJobStatus.SENT)
                    .attempts(1).dueAt(Instant.now()).availableAt(Instant.now()).build());
            var transfer = Notification.builder().user(reader).title("Succession update").content("Update").type("SUCCESSION_UPDATE").status(NotificationStatus.SENT).build();
            em.persist(transfer);
            var notice = new SuccessionNotice();
            notice.setClanId(clan.getId()); notice.setRecipientUserId(reader.getId());
            notice.setReferenceType("BRANCH"); notice.setReferenceId(123L);
            notice.setNotificationId(transfer.getId()); notice.setSourceKey("test:" + transfer.getId());
            em.persist(notice);
        });
        Set<Long> ids = new HashSet<>();
        Set<String> categories = new HashSet<>();
        for (int page = 0; page < 4; page++) {
            var result = api(reader, "GET", INBOX + "?size=1&page=" + page, null, 200);
            assertThat(result.path("totalElements").asLong()).isEqualTo(4);
            assertThat(result.path("unreadCount").asLong()).isEqualTo(4);
            assertThat(result.path("content").size()).isEqualTo(1);
            var row = result.path("content").get(0);
            ids.add(row.path("id").asLong()); categories.add(row.path("category").asText());
        }
        assertThat(ids).hasSize(4);
        assertThat(categories).containsExactlyInAnyOrder("EVENT", "DONATION", "SUCCESSION");
        assertThat(api(reader, "GET", INBOX + "?category=DONATION", null, 200).path("totalElements").asLong()).isEqualTo(2);
        assertThat(api(reader, "GET", INBOX + "?q=gathering", null, 200).path("totalElements").asLong()).isEqualTo(1);
        assertThat(api(newUser(), "GET", INBOX, null, 200).path("totalElements").asLong()).isZero();
        for (long id : ids) {
            send(reader, "POST", INBOX + "/" + id + "/read", null, 204);
        }
        assertThat(api(reader, "GET", INBOX + "?status=UNREAD", null, 200).path("totalElements").asLong()).isZero();
        assertThat(api(reader, "GET", INBOX + "?status=READ", null, 200).path("totalElements").asLong()).isEqualTo(4);
        tx(() -> em.createQuery("update ClanMembership m set m.status=:status where m.user.id=:user and m.clan.id=:clan")
                .setParameter("status", MembershipStatus.REMOVED).setParameter("user", reader.getId()).setParameter("clan", clan.getId()).executeUpdate());
        var remaining = api(reader, "GET", INBOX, null, 200);
        assertThat(remaining.path("totalElements").asLong()).isEqualTo(1); // retained donor history only
        assertThat(remaining.at("/content/0/kind").asText()).isEqualTo("CONFIRM_RECEIPT");
    }

    @Test
    void refundLinksAndIssueLinksArePreserved() throws Exception {
        var donation = received(100);
        var refund = refundRequest(donation, 50);
        long refundId = refund.at("/entry/refundRequestId").asLong();
        var inbox = api(owner, "GET", INBOX + "?category=DONATION", null, 200);
        assertThat(inbox.at("/content/0/refundRequestId").asLong()).isEqualTo(refundId);
        assertThat(inbox.at("/content/0/referenceId").asLong()).isEqualTo(donation.path("id").asLong());
        var issue = api(reader, "POST", dp(refund.path("donation")) + "/issues", command(refund.path("donation")), 200);
        inbox = api(owner, "GET", INBOX + "?category=DONATION", null, 200);
        assertThat(inbox.at("/content/0/issueId").asLong()).isEqualTo(issue.at("/entry/id").asLong());
    }
}
