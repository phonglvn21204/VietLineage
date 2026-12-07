package com.company.project.module.donation;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.donation.entity.DonationNotice;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.repository.DonationNoticeRepository;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.dao.DataIntegrityViolationException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class DonationNotificationIntegrationTest extends DonationFinancialFixture {
    private static final String INBOX = "/api/v1/donations/notifications";
    @SpyBean private DonationNoticeRepository notices;

    @Test
    void publicationNotifiesActiveMemberOnceAndRevokesAccessAfterLeaving() throws Exception {
        JsonNode c = campaign();
        JsonNode row = notice(reader, "CAMPAIGN_OPENED");
        assertThat(row.path("campaignId").asLong()).isEqualTo(c.path("id").asLong());
        assertThat(row.path("clanId").asLong()).isEqualTo(clan.getId());
        assertThat(row.hasNonNull("donationId")).isFalse();
        assertThat(unread(reader)).isEqualTo(1);
        assertThat(unread(owner)).isZero();
        assertThat(unread(newUser())).isZero();
        api(owner, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/open",
                Map.of("expectedVersion", c.path("version").asLong()), 409);
        assertThat(kinds(reader)).containsExactly("CAMPAIGN_OPENED");
        long noticeId = row.path("id").asLong();
        read(reader, noticeId, 204);
        assertThat(unread(reader)).isZero();
        tx(() -> em.createQuery("update ClanMembership m set m.status=:status where m.user.id=:user and m.clan.id=:clan")
                .setParameter("status", MembershipStatus.REMOVED).setParameter("user", reader.getId())
                .setParameter("clan", clan.getId()).executeUpdate());
        assertThat(kinds(reader)).isEmpty();
        read(reader, noticeId, 404);
    }

    @Test
    void mixedNoticePagesAndCountsUseTheSameLiveAuthorization() throws Exception {
        JsonNode d = received(100);
        long financial = notice(reader, "CONFIRM_RECEIPT").path("id").asLong();
        long publication = notice(reader, "CAMPAIGN_OPENED").path("id").asLong();
        JsonNode first = api(reader, "GET", INBOX + "?page=0&size=1", null, 200);
        JsonNode second = api(reader, "GET", INBOX + "?page=1&size=1", null, 200);
        assertThat(first.path("totalElements").asLong()).isEqualTo(2);
        assertThat(second.path("totalElements").asLong()).isEqualTo(2);
        assertThat(first.at("/content/0/id").asLong()).isEqualTo(financial);
        assertThat(second.at("/content/0/id").asLong()).isEqualTo(publication);
        assertThat(unread(reader)).isEqualTo(2);
        assertThat(api(newUser(), "GET", INBOX + "?page=0&size=1", null, 200)
                .path("totalElements").asLong()).isZero();

        tx(() -> em.createQuery("update ClanMembership m set m.status=:status where m.user.id=:user and m.clan.id=:clan")
                .setParameter("status", MembershipStatus.REMOVED).setParameter("user", reader.getId())
                .setParameter("clan", clan.getId()).executeUpdate());
        assertThat(api(reader, "GET", INBOX + "?page=0&size=1", null, 200)
                .path("totalElements").asLong()).isEqualTo(1);
        assertThat(api(reader, "GET", INBOX + "?page=1&size=1", null, 200)
                .path("content").isEmpty()).isTrue();
        assertThat(unread(reader)).isEqualTo(1);
        read(reader, publication, 404);
        read(reader, financial, 204);
        assertThat(unread(reader)).isZero();
        assertThat(saved(d).getConfirmedAmount()).isEqualByComparingTo("100");
    }

    @Test
    void claimNotifiesOnlyOwnerAndIdenticalReplayDoesNotResend() throws Exception {
        JsonNode c = campaign();
        String path = campaignsPath() + "/" + c.path("id").asLong() + "/donations";
        String key = UUID.randomUUID().toString();
        JsonNode first = api(reader, "POST", path, claim(c, 100).put("message", PRIVATE_MARKER), key, 201);
        api(reader, "POST", path, claim(c, 100).put("message", PRIVATE_MARKER), key, 201);
        JsonNode page = inbox(owner);
        assertThat(page.path("totalElements").asInt()).isEqualTo(1);
        assertThat(page.at("/content/0/donationId").asLong()).isEqualTo(first.at("/donation/id").asLong());
        assertThat(page.at("/content/0/kind").asText()).isEqualTo("CREATE_DONATION");
        assertThat(kinds(reader)).containsExactly("CAMPAIGN_OPENED");
        assertThat(unread(owner)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from notification_deliveries nd join donation_notices dn "
                + "on nd.notification_id=dn.notification_id where dn.donation_id=? and nd.channel='IN_APP' and nd.status='SENT'",
                Long.class, first.at("/donation/id").asLong())).isEqualTo(1);
    }

    @Test
    void selfDonationCreatesOneNoticeNotTwoAudiences() throws Exception {
        pending(owner, campaign(), 100);
        assertThat(inbox(owner).path("totalElements").asInt()).isEqualTo(1);
        assertThat(unread(owner)).isEqualTo(1);
    }

    @Test
    void rejectionNotifiesDonorAndIsNotARefund() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        api(owner, "POST", dp(d) + "/reviews", command(d).put("decision", "REJECT_CLAIM"), 200);
        assertThat(kinds(reader)).containsExactly("REJECT_CLAIM", "CAMPAIGN_OPENED");
        assertThat(saved(d).getRefundedAmount()).isZero();
    }

    @Test
    void refundApprovalAndActualPartialTransferProduceSeparateNotices() throws Exception {
        JsonNode d = received(100);
        JsonNode r = refundRequest(d, 80);
        Long id = r.at("/entry/refundRequestId").asLong();
        d = approve(r.path("donation"), id, 80).path("donation");
        assertThat(kinds(owner)).contains("CREATE_DONATION", "REQUEST_REFUND");
        assertThat(notice(owner, "REQUEST_REFUND").path("refundRequestId").asLong()).isEqualTo(id);
        assertThat(kinds(reader)).contains("CONFIRM_RECEIPT", "APPROVE_REFUND");
        assertThat(notice(reader, "APPROVE_REFUND").path("refundRequestId").asLong()).isEqualTo(id);
        JsonNode p = proof(d, "REFUND_TRANSFER", id);
        d = api(owner, "POST", dp(d) + "/refund-requests/" + id + "/transfers", bankBody(d, 30, p, UUID.randomUUID().toString())
                .put("expectedRequestVersion", 1), 200).path("donation");
        assertThat(kinds(reader)).contains("REFUND_TRANSFER");
        assertThat(saved(d).getRefundedAmount()).isEqualByComparingTo("30");
        d = api(owner, "POST", dp(d) + "/refund-requests/" + id + "/release", command(d)
                .put("expectedRequestVersion", 2).put("noOutstandingTransfer", true), 200).path("donation");
        assertThat(kinds(reader)).contains("RELEASE_REFUND");
        assertThat(saved(d).getRefundedAmount()).isEqualByComparingTo("30");
    }

    @Test
    void issueGoesToOtherPartyAndReviewGoesToDonor() throws Exception {
        JsonNode d = received(100);
        JsonNode result = api(reader, "POST", dp(d) + "/issues", command(d), 200);
        Long issue = result.at("/entry/id").asLong();
        assertThat(kinds(owner)).contains("OPEN_ISSUE");
        assertThat(notice(owner, "OPEN_ISSUE").path("issueId").asLong()).isEqualTo(issue);
        d = api(owner, "POST", dp(d) + "/issues/" + issue + "/review",
                command(result.path("donation")).put("state", "UNDER_REVIEW"), 200).path("donation");
        assertThat(kinds(reader)).contains("REVIEW_ISSUE");
        assertThat(notice(reader, "REVIEW_ISSUE").path("issueId").asLong()).isEqualTo(issue);
        api(owner, "POST", dp(d) + "/issues", command(d), 200);
        assertThat(kinds(reader)).contains("OPEN_ISSUE");
    }

    @Test
    void campaignCancellationNotifiesEachDonorOnceEvenUnderPrivacyHold() throws Exception {
        var event = event(EventStatus.PUBLISHED, START, null, member, location);
        JsonNode c = campaign(account(), event.getId());
        pending(reader, c, 100);
        pending(reader, c, 200);
        pending(owner, c, 300);
        var hold = privacyRequest();
        send(owner, "POST", privacyBase() + "/" + hold.path("id").asLong() + "/process", privacyBody(hold, false), 200);
        api(owner, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/cancel",
                Map.of("expectedVersion", c.path("version").asLong(), "reason", PRIVATE_MARKER), 200);
        assertThat(kinds(reader)).containsExactly("CAMPAIGN_CANCELLED");
        assertThat(kinds(owner).stream().filter("CAMPAIGN_CANCELLED"::equals).count()).isEqualTo(1);
        api(reader, "GET", campaignsPath() + "/" + c.path("id").asLong(), null, 404);
        api(owner, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/cancel",
                Map.of("expectedVersion", c.path("version").asLong(), "reason", PRIVATE_MARKER), 409);
        assertThat(kinds(reader)).containsExactly("CAMPAIGN_CANCELLED");
    }

    @Test
    void readIsIdempotentPrivateAndDoesNotChangeFinancialState() throws Exception {
        JsonNode d = received(100);
        long version = saved(d).getVersion();
        long id = inbox(reader).at("/content/0/id").asLong();
        read(owner, id, 404);
        read(newUser(), id, 404);
        read(reader, id, 204);
        read(reader, id, 204);
        assertThat(unread(reader)).isEqualTo(1); // The publication notice is still unread.
        assertThat(inbox(reader).at("/content/0/status").asText()).isEqualTo("READ");
        assertThat(saved(d).getVersion()).isEqualTo(version);
        assertThat(saved(d).getConfirmedAmount()).isEqualByComparingTo("100");
    }

    @Test
    void formerOwnerCannotReadOrCountOwnerNoticesAndNewOwnerCannotInheritThem() throws Exception {
        pending(reader, campaign(), 100);
        long id = inbox(owner).at("/content/0/id").asLong();
        User next = newUser();
        tx(() -> em.createQuery("update Clan c set c.owner=:owner where c.id=:clan")
                .setParameter("owner", next).setParameter("clan", clan.getId()).executeUpdate());
        assertThat(inbox(owner).path("totalElements").asInt()).isZero();
        assertThat(unread(owner)).isZero();
        assertThat(unread(next)).isZero();
        read(owner, id, 404);
        read(next, id, 404);
    }

    @Test
    void donorKeepsPrivateNotificationsAfterLeavingClan() throws Exception {
        received(100);
        long id = inbox(reader).at("/content/0/id").asLong();
        tx(() -> em.createQuery("update ClanMembership m set m.status=:status where m.user.id=:user and m.clan.id=:clan")
                .setParameter("status", MembershipStatus.REMOVED).setParameter("user", reader.getId())
                .setParameter("clan", clan.getId()).executeUpdate());
        assertThat(unread(reader)).isEqualTo(1);
        read(reader, id, 204);
        assertThat(inbox(reader).path("totalElements").asInt()).isEqualTo(1);
    }

    @Test
    void nullOwnerDoesNotHideDonorHistoryOrBreakDonorIssue() throws Exception {
        JsonNode d = received(100);
        long id = inbox(reader).at("/content/0/id").asLong();
        tx(() -> em.createQuery("update Clan c set c.owner=null where c.id=:clan")
                .setParameter("clan", clan.getId()).executeUpdate());
        assertThat(unread(reader)).isEqualTo(1);
        api(reader, "POST", dp(d) + "/issues", command(d), 200);
        read(reader, id, 204);
        assertThat(unread(owner)).isZero();
    }

    @Test
    void pagingAndCountApplyTheSameRecipientAclAndNeverIncludeEventInboxRows() throws Exception {
        JsonNode c = campaign();
        for (int i = 0; i < 3; i++) {
            pending(reader, c, 100 + i);
        }
        var first = api(owner, "GET", INBOX + "?size=2&page=0", null, 200);
        var second = api(owner, "GET", INBOX + "?size=2&page=1", null, 200);
        assertThat(first.path("totalElements").asInt()).isEqualTo(3);
        assertThat(second.path("totalElements").asInt()).isEqualTo(3);
        assertThat(first.path("content").size()).isEqualTo(2);
        assertThat(second.path("content").size()).isEqualTo(1);
        assertThat(first.at("/content/0/id").asLong()).isGreaterThan(first.at("/content/1/id").asLong());
        assertThat(first.at("/content/1/id").asLong()).isGreaterThan(second.at("/content/0/id").asLong());
        assertThat(inbox(newUser()).path("totalElements").asInt()).isZero();
        assertThat(api(owner, "GET", "/api/v1/notifications", null, 200).path("totalElements").asInt()).isZero();
    }

    @Test
    void noticeFailureRollsBackClaimJournalCommandAndDelivery() throws Exception {
        JsonNode c = campaign();
        long before = jdbc.queryForObject("select count(*) from notifications", Long.class);
        doThrow(new DataIntegrityViolationException("synthetic-unknown-integrity")).when(notices).saveAndFlush(any(DonationNotice.class));
        api(reader, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/donations", claim(c, 100), 500);
        assertThat(jdbc.queryForObject("select count(*) from donations where campaign_id=?", Long.class, c.path("id").asLong())).isZero();
        assertThat(jdbc.queryForObject("select count(*) from notifications", Long.class)).isEqualTo(before);
    }

    @Test
    void noticeFailureRollsBackCampaignCancellationAndItsPartialFanout() throws Exception {
        JsonNode c = campaign();
        pending(reader, c, 100);
        long before = jdbc.queryForObject("select count(*) from donation_notices", Long.class);
        doThrow(new DataIntegrityViolationException("synthetic-unknown-integrity")).when(notices).save(any(DonationNotice.class));
        api(owner, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/cancel",
                Map.of("expectedVersion", c.path("version").asLong(), "reason", "Synthetic reason"), 500);
        assertThat(campaigns.findById(c.path("id").asLong()).orElseThrow().getVersion()).isEqualTo(c.path("version").asLong());
        assertThat(jdbc.queryForObject("select count(*) from donation_notices", Long.class)).isEqualTo(before);
    }

    @Test
    void blockedBankPolicyDoesNotCreateNotifications() throws Exception {
        JsonNode c = campaign();
        doThrow(DonationException.bankPolicyUnavailable())
                .when(bankPolicy).requireSource(any());
        api(reader, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/donations", claim(c, 100), 409);
        assertThat(unread(owner)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"?page=-1", "?size=0", "?size=101", "?page=2147483647&size=100", "?size=1&size=2", "?userId=1", "?status=SENT", "?page="})
    void strictQueryDoesNotAcceptClientRecipientOrBadPaging(String query) throws Exception {
        api(reader, "GET", INBOX + query, null, 400);
    }

    @Test
    void readRejectsBodyQueryAndInvalidIds() throws Exception {
        pending(owner, campaign(), 100);
        long id = inbox(owner).at("/content/0/id").asLong();
        api(owner, "POST", INBOX + "/" + id + "/read", Map.of("status", "READ"), 400);
        api(owner, "POST", INBOX + "/" + id + "/read?userId=1", null, 400);
        read(owner, 0, 400);
        read(owner, Long.MAX_VALUE, 404);
        assertThat(unread(owner)).isEqualTo(1);
    }

    @Test
    void missingInvalidAndInactiveTokensCannotAccessNotifications() throws Exception {
        pending(owner, campaign(), 100);
        api(null, "GET", INBOX, null, 401);
        assertThat(mvc.perform(get(INBOX).header("Authorization", "Bearer invalid-token")).andReturn()
                .getResponse().getStatus()).isEqualTo(401);
        tx(() -> em.createQuery("update User u set u.status=:status where u.id=:id")
                .setParameter("status", UserStatus.INACTIVE).setParameter("id", owner.getId()).executeUpdate());
        api(owner, "GET", INBOX, null, 401);
    }

    private JsonNode notice(User user, String kind) throws Exception {
        for (JsonNode row : inbox(user).path("content")) {
            if (kind.equals(row.path("kind").asText())) return row;
        }
        throw new AssertionError("Missing notice: " + kind);
    }

    private JsonNode inbox(User user) throws Exception {
        JsonNode result = api(user, "GET", INBOX, null, 200);
        assertThat(result.toString()).doesNotContain(PRIVATE_MARKER, "amount", "bank", "accountNumber", "email", "phone",
                "eventId", "memberId", "location", "reason", "message", "proof", "sourceKey", "recipientId");
        result.path("content").forEach(row -> {
            if (!"CAMPAIGN_OPENED".equals(row.path("kind").asText())) {
                assertThat(row.has("campaignId")).isFalse();
            }
        });
        return result;
    }

    private List<String> kinds(User user) throws Exception {
        var rows = inbox(user).path("content");
        var kinds = new ArrayList<String>();
        rows.forEach(row -> kinds.add(row.path("kind").asText()));
        return kinds;
    }

    private long unread(User user) throws Exception {
        return api(user, "GET", INBOX + "/unread-count", null, 200).asLong();
    }

    private void read(User user, long id, int status) throws Exception {
        var result = mvc.perform(post(INBOX + "/" + id + "/read").header("Authorization", bearer(user))).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(status);
        assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
        if (status == 204) {
            assertThat(result.getResponse().getContentAsString()).isEmpty();
        } else {
            assertThat(json.readTree(result.getResponse().getContentAsString()).has("data")).isFalse();
        }
    }
}
