package com.company.project.module.donation;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.donation.enums.DonationRecordOrigin;
import com.company.project.module.donation.enums.DonationStatus;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.user.entity.User;
import com.company.project.module.donation.exception.DonationException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

class DonationFinancialIntegrationTest extends DonationFinancialFixture {
    @Test
    void unapprovedBankIntakeFailsClosedWithoutCreatingClaim() throws Exception {
        JsonNode c = campaign();
        doThrow(DonationException.bankPolicyUnavailable()).when(bankPolicy).requireSource(any());
        var result = finance(reader, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/donations",
                claim(c, 100), UUID.randomUUID().toString());
        assertThat(result.status()).isEqualTo(409);
        assertThat(result.body().path("errorCode").asText()).isEqualTo("DONATION_BANK_POLICY_UNAPPROVED");
        assertThat(jdbc.queryForObject("select count(*) from donations where campaign_id=?", Long.class, c.path("id").asLong())).isZero();
    }

    @Test
    void missingKeyDuplicateJsonQueryAndUnknownFieldsDoNotCreateCommands() throws Exception {
        JsonNode c = campaign();
        String path = campaignsPath() + "/" + c.path("id").asLong() + "/donations";
        api(reader, "POST", path, claim(c, 100), null, 400);
        api(reader, "POST", path, claim(c, 100), "invalid key", 400);
        api(reader, "POST", path + "?unexpected=1", claim(c, 100), 400);
        api(reader, "POST", path, "{\"amount\":100,\"amount\":200}", 400);
        assertThat(jdbc.queryForObject("select count(*) from donations where campaign_id=?", Long.class, c.path("id").asLong())).isZero();
    }

    @Test
    void disabledAccountBlocksNewInstructionsButNotLateReview() throws Exception {
        JsonNode a = account();
        JsonNode c = campaign(a, null);
        JsonNode d = pending(reader, c, 100);
        api(owner, "PATCH", "/api/v1/clans/" + clan.getId() + "/fund-accounts/" + a.path("id").asLong(),
                Map.of("expectedVersion", 0, "enabled", false), 200);
        api(reader, "GET", dp(d) + "/transfer-instructions", null, 409);
        assertThat(confirm(d, 100, UUID.randomUUID().toString()).at("/donation/status").asText()).isEqualTo("SUCCESS");
    }

    @Test
    void rejectedRefundDoesNotReserveAndOtherDonationRequestCannotBeAdopted() throws Exception {
        JsonNode a = received(100);
        JsonNode b = received(100);
        JsonNode r = refundRequest(a, 100);
        Long id = r.at("/entry/refundRequestId").asLong();
        api(owner, "POST", dp(b) + "/refund-requests/" + id + "/review",
                command(b).put("expectedRequestVersion", 0).put("decision", "APPROVE").put("amount", 100), 404);
        a = api(owner, "POST", dp(a) + "/refund-requests/" + id + "/review",
                command(r.path("donation")).put("expectedRequestVersion", 0).put("decision", "REJECT"), 200).path("donation");
        assertThat(a.path("reservedRefundAmount").asInt()).isZero();
        assertThat(api(reader, "GET", dp(a) + "/refund-requests", null, 200).at("/content/0/status").asText()).isEqualTo("REJECTED");
    }

    @Test
    void interventionMakesAmountConsentStaleRatherThanSilentlyReusingIt() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        JsonNode p = proof(d, "REVIEW", null);
        String ref = UUID.randomUUID().toString();
        JsonNode consent = api(reader, "POST", dp(d) + "/amount-consents", command(d).put("amount", 120)
                .put("bankReference", ref).put("bankOccurredAt", "2026-01-01T12:00:00"), 200);
        d = api(reader, "POST", dp(d) + "/issues", command(consent.path("donation")), 200).path("donation");
        api(owner, "POST", dp(d) + "/reviews", bankBody(d, 120, p, ref).put("decision", "CONFIRM_RECEIPT")
                .put("mismatchConsentId", consent.at("/entry/id").asLong()), 409);
        assertThat(saved(d).getConfirmedAmount()).isEqualByComparingTo("0");
    }

    @Test
    void claimIsNotReceiptAndReplayIsAtomicAndRequestBound() throws Exception {
        JsonNode c = campaign();
        String path = campaignsPath() + "/" + c.path("id").asLong() + "/donations";
        String key = UUID.randomUUID().toString();
        ObjectNode body = claim(c, 100);
        JsonNode first = api(reader, "POST", path, body, key, 201);
        JsonNode retry = api(reader, "POST", path, body, key, 201);
        assertThat(retry).isEqualTo(first);
        JsonNode d = first.path("donation");
        assertThat(d.path("status").asText()).isEqualTo("PENDING");
        assertThat(d.path("confirmedAmount").asInt()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from donation_financial_entries where donation_id=?", Long.class,
                d.path("id").asLong())).isEqualTo(1);
        api(reader, "POST", path, claim(c, 101), key, 409);
        assertThat(api(reader, "GET", dp(d) + "/transfer-instructions", null, 200).path("accountNumber").asText()).startsWith("000");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1.5", "1e2", "\"100\"", "9999999999999", "null"})
    void moneyCannotBeCoerced(String value) throws Exception {
        JsonNode c = campaign();
        String body = "{\"amount\":" + value + ",\"currency\":\"VND\",\"expectedCampaignVersion\":1,\"expectedFundAccountVersion\":0}";
        api(reader, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/donations", body, 400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"donorId", "confirmedAmount", "status", "selfReviewed", "receiverId"})
    void clientCannotAssignFinancialAuthority(String field) throws Exception {
        JsonNode c = campaign();
        api(reader, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/donations", claim(c, 100).put(field, 1), 400);
    }

    @Test
    void securityCountAndHistoryArePrivateEvenAfterMembershipRemoval() throws Exception {
        JsonNode c = campaign();
        JsonNode d = pending(reader, c, 100);
        User outsider = newUser();
        api(outsider, "GET", dp(d), null, 404);
        api(outsider, "GET", dp(d) + "/history", null, 404);
        api(reader, "GET", "/api/v1/clans/" + clan.getId() + "/donations", null, 403);
        api(null, "GET", dp(d), null, 401);
        tx(() -> em.createQuery("update ClanMembership m set m.status=:status where m.user.id=:user and m.clan.id=:clan")
                .setParameter("status", MembershipStatus.INACTIVE).setParameter("user", reader.getId()).setParameter("clan", clan.getId()).executeUpdate());
        assertThat(api(reader, "GET", "/api/v1/donations/me", null, 200).path("totalElements").asLong()).isEqualTo(1);
        api(reader, "GET", dp(d), null, 200);
        api(reader, "POST", dp(d) + "/issues", command(d), 200);
        api(reader, "GET", dp(d) + "/transfer-instructions", null, 404);
        api(reader, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/donations", claim(c, 100), 404);
    }

    @Test
    void ownerCanSelfReviewButFlagDoesNotImplyIndependentVerification() throws Exception {
        JsonNode d = pending(owner, campaign(), 100);
        JsonNode result = confirm(d, 100, UUID.randomUUID().toString());
        assertThat(result.at("/entry/selfReviewed").asBoolean()).isTrue();
        assertThat(result.at("/donation/status").asText()).isEqualTo("SUCCESS");
        assertThat(result.toString()).doesNotContain("email", "phone", "bankReference", "sealedKey", "eventId", "memberId");
    }

    @Test
    void rejectAndIssueReviewDoNotPretendMoneyWasReturned() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        JsonNode issue = api(reader, "POST", dp(d) + "/issues", command(d), 200);
        d = issue.path("donation");
        Long root = issue.path("entry").path("id").asLong();
        api(owner, "POST", dp(d) + "/issues/" + root + "/review", command(d).put("state", "RESOLVED"), 409);
        d = api(owner, "POST", dp(d) + "/issues/" + root + "/review", command(d).put("state", "UNDER_REVIEW"), 200).path("donation");
        d = api(owner, "POST", dp(d) + "/issues/" + root + "/review", command(d).put("state", "RESOLVED"), 200).path("donation");
        assertThat(api(reader, "GET", dp(d) + "/issues", null, 200).at("/content/0/issueState").asText()).isEqualTo("RESOLVED");
        api(owner, "POST", dp(d) + "/issues/" + root + "/review", command(d).put("state", "UNDER_REVIEW"), 409);
        JsonNode rejected = api(owner, "POST", dp(d) + "/reviews", command(d).put("decision", "REJECT_CLAIM"), 200).path("donation");
        assertThat(rejected.path("status").asText()).isEqualTo("FAILED");
        assertThat(rejected.path("refundedAmount").asInt()).isZero();
    }

    @Test
    void mismatchNeedsExactFreshDonorConsentAndKeepsDeclaredAmount() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        JsonNode p = proof(d, "REVIEW", null);
        String reference = UUID.randomUUID().toString();
        api(owner, "POST", dp(d) + "/reviews", bankBody(d, 120, p, reference).put("decision", "CONFIRM_RECEIPT"), 409);
        JsonNode consent = api(reader, "POST", dp(d) + "/amount-consents", command(d).put("amount", 120)
                .put("bankReference", reference).put("bankOccurredAt", "2026-01-01T12:00:00"), 200);
        d = consent.path("donation");
        ObjectNode body = bankBody(d, 120, p, reference).put("decision", "CONFIRM_RECEIPT")
                .put("mismatchConsentId", consent.path("entry").path("id").asLong());
        api(owner, "POST", dp(d) + "/reviews", body.deepCopy().put("bankReference", reference + "-other"), 409);
        JsonNode result = api(owner, "POST", dp(d) + "/reviews", body, 200).path("donation");
        assertThat(result.path("declaredAmount").asInt()).isEqualTo(100);
        assertThat(result.path("confirmedAmount").asInt()).isEqualTo(120);
    }

    @Test
    void receiptRegistryPreservesLeadingZeroAndCannotBeConsumedAcrossDonations() throws Exception {
        JsonNode c = campaign();
        JsonNode first = pending(reader, c, 100);
        String reference = "000" + UUID.randomUUID();
        confirm(first, 100, reference);
        JsonNode second = pending(reader, c, 100);
        JsonNode p = proof(second, "REVIEW", null);
        api(owner, "POST", dp(second) + "/reviews", bankBody(second, 100, p, reference).put("decision", "CONFIRM_RECEIPT"), 409);
        assertThat(saved(second).getConfirmedAmount()).isEqualByComparingTo("0");
        confirm(second, 100, reference.substring(3));
        assertThat(jdbc.queryForObject("select count(*) from donation_bank_transactions where reference_value in (?,?)", Long.class,
                reference, reference.substring(3))).isEqualTo(2);
    }

    @Test
    void ownerReplayRechecksCurrentAccessAndMutationVersion() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        ObjectNode body = command(d).put("decision", "REJECT_CLAIM");
        String key = UUID.randomUUID().toString();
        JsonNode result = api(owner, "POST", dp(d) + "/reviews", body, key, 200);
        assertThat(api(owner, "POST", dp(d) + "/reviews", body, key, 200)).isEqualTo(result);
        api(owner, "POST", dp(d) + "/reviews", body, UUID.randomUUID().toString(), 409);
        User replacement = newUser();
        tx(() -> em.createQuery("update Clan c set c.owner=:owner where c.id=:id")
                .setParameter("owner", replacement).setParameter("id", clan.getId()).executeUpdate());
        api(owner, "POST", dp(d) + "/reviews", body, key, 404);
        api(replacement, "GET", dp(d), null, 200);
    }

    @Test
    void lateConfirmationSurvivesCancellationAndPrivacyHoldWithoutLeakingReference() throws Exception {
        var e = event(EventStatus.PUBLISHED, START, null, member, location);
        JsonNode c = campaign(account(), e.getId());
        JsonNode d = pending(reader, c, 100);
        api(owner, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/cancel",
                Map.of("expectedVersion", c.path("version").asLong(), "reason", "Synthetic cancellation"), 200);
        JsonNode request = privacyRequest();
        send(owner, "POST", privacyBase() + "/" + request.path("id").asLong() + "/process",
                privacyBody(request, false), 200);
        api(reader, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/donations", claim(c, 100), 409);
        d = confirm(d, 100, UUID.randomUUID().toString()).path("donation");
        assertThat(d.path("refundDue").asBoolean()).isTrue();
        assertThat(api(reader, "GET", dp(d), null, 200).toString()).doesNotContain(PRIVATE_MARKER, "eventId", "relatedMember", "location");
        refundRequest(d, 100);
    }

    @Test
    void refundReservationsPartialTransfersReleaseAndFinalRefundRemainSeparate() throws Exception {
        JsonNode d = received(100);
        JsonNode request = refundRequest(d, 80);
        d = request.path("donation");
        Long rid = request.path("entry").path("refundRequestId").asLong();
        d = approve(d, rid, 80).path("donation");
        assertThat(d.path("reservedRefundAmount").asInt()).isEqualTo(80);
        JsonNode p = proof(d, "REFUND_TRANSFER", rid);
        d = api(owner, "POST", dp(d) + "/refund-requests/" + rid + "/transfers",
                bankBody(d, 30, p, UUID.randomUUID().toString()).put("expectedRequestVersion", 1), 200).path("donation");
        assertThat(d.path("refundState").asText()).isEqualTo("PARTIAL");
        assertThat(d.path("reservedRefundAmount").asInt()).isEqualTo(50);
        d = api(owner, "POST", dp(d) + "/refund-requests/" + rid + "/release", command(d)
                .put("expectedRequestVersion", 2).put("noOutstandingTransfer", true), 200).path("donation");
        JsonNode refunds = api(reader, "GET", dp(d) + "/refund-requests", null, 200);
        assertThat(refunds.at("/content/0/status").asText()).isEqualTo("PARTIALLY_RELEASED");
        assertThat(refunds.at("/content/0/completedAmount").asInt()).isEqualTo(30);
        assertThat(refunds.at("/content/0/releasedAmount").asInt()).isEqualTo(50);
        JsonNode second = refundRequest(d, 70);
        d = second.path("donation");
        Long secondId = second.at("/entry/refundRequestId").asLong();
        d = approve(d, secondId, 70).path("donation");
        p = proof(d, "REFUND_TRANSFER", secondId);
        d = api(owner, "POST", dp(d) + "/refund-requests/" + secondId + "/transfers",
                bankBody(d, 70, p, UUID.randomUUID().toString()).put("expectedRequestVersion", 1), 200).path("donation");
        assertThat(d.path("status").asText()).isEqualTo("REFUNDED");
        assertThat(d.path("refundState").asText()).isEqualTo("FULL");
        assertThat(d.path("confirmedAmount").asInt()).isEqualTo(100);
        assertThat(d.path("reservedRefundAmount").asInt()).isZero();
        JsonNode summary = api(reader, "GET", campaignsPath() + "/" + d.path("campaignId").asLong() + "/summary", null, 200);
        assertThat(summary.path("originalReceived").asInt()).isEqualTo(100);
        assertThat(summary.path("completedRefund").asInt()).isEqualTo(100);
        assertThat(summary.path("netRecordedReceived").asInt()).isZero();
    }

    @Test
    void releasedReservationCanBeReusedButWithdrawDoesNotReleaseApprovedMoney() throws Exception {
        JsonNode d = received(100);
        JsonNode r = refundRequest(d, 100);
        d = r.path("donation");
        Long rid = r.at("/entry/refundRequestId").asLong();
        d = approve(d, rid, 100).path("donation");
        api(reader, "POST", dp(d) + "/refund-requests/" + rid + "/withdraw",
                command(d).put("expectedRequestVersion", 1), 409);
        api(owner, "POST", dp(d) + "/refund-requests/" + rid + "/release",
                command(d).put("expectedRequestVersion", 1).put("noOutstandingTransfer", false), 400);
        d = api(owner, "POST", dp(d) + "/refund-requests/" + rid + "/release",
                command(d).put("expectedRequestVersion", 1).put("noOutstandingTransfer", true), 200).path("donation");
        assertThat(api(reader, "GET", dp(d) + "/refund-requests", null, 200).at("/content/0/status").asText()).isEqualTo("RELEASED");
        r = refundRequest(d, 100);
        api(reader, "POST", dp(d) + "/refund-requests/" + r.at("/entry/refundRequestId").asLong() + "/withdraw",
                command(r.path("donation")).put("expectedRequestVersion", 0), 200);
    }

    @Test
    void correctionPreservesReceiptAndCannotReduceBelowReservations() throws Exception {
        JsonNode d = received(100);
        JsonNode r = refundRequest(d, 60);
        d = approve(r.path("donation"), r.at("/entry/refundRequestId").asLong(), 60).path("donation");
        String reference = jdbc.queryForObject("select reference_value from donation_bank_transactions where donation_id=? and direction='IN'",
                String.class, d.path("id").asLong());
        JsonNode p = proof(d, "ADJUSTMENT", null);
        JsonNode consent = api(reader, "POST", dp(d) + "/amount-consents", command(d).put("amount", 50)
                .put("bankReference", reference).put("bankOccurredAt", "2026-01-01T12:00:00"), 200);
        d = consent.path("donation");
        api(owner, "POST", dp(d) + "/adjustments", command(d).put("correctedAmount", 50).put("proofId", p.path("id").asLong())
                .put("mismatchConsentId", consent.at("/entry/id").asLong()), 409);
        consent = api(reader, "POST", dp(d) + "/amount-consents", command(d).put("amount", 80)
                .put("bankReference", reference).put("bankOccurredAt", "2026-01-01T12:00:00"), 200);
        d = consent.path("donation");
        d = api(owner, "POST", dp(d) + "/adjustments", command(d).put("correctedAmount", 80).put("proofId", p.path("id").asLong())
                .put("mismatchConsentId", consent.at("/entry/id").asLong()), 200).path("donation");
        assertThat(d.path("declaredAmount").asInt()).isEqualTo(100);
        assertThat(d.path("confirmedAmount").asInt()).isEqualTo(80);
        assertThat(jdbc.queryForObject("select count(*) from donation_bank_transactions where donation_id=?", Long.class, d.path("id").asLong())).isEqualTo(1);
    }

    @Test
    void cancelPurposeChangeNeedsDonorConsentSameIdentityAndNoSecondBankReceipt() throws Exception {
        JsonNode a = account();
        JsonNode source = campaign(a, null);
        JsonNode target = campaign(a, null);
        JsonNode d = confirm(pending(reader, source, 100), 100, UUID.randomUUID().toString()).path("donation");
        JsonNode cancelled = api(owner, "POST", campaignsPath() + "/" + source.path("id").asLong() + "/cancel",
                Map.of("expectedVersion", source.path("version").asLong(), "reason", "Synthetic cancellation"), 200);
        ObjectNode body = command(d).put("choice", "CHANGE_PURPOSE").put("amount", 60)
                .put("targetCampaignId", target.path("id").asLong()).put("expectedCampaignVersion", cancelled.path("version").asLong())
                .put("expectedTargetCampaignVersion", target.path("version").asLong());
        api(owner, "POST", dp(d) + "/disposition-consents", body, 403);
        JsonNode wrongTarget = campaign();
        api(reader, "POST", dp(d) + "/disposition-consents", body.deepCopy().put("targetCampaignId", wrongTarget.path("id").asLong()), 400);
        d = api(reader, "POST", dp(d) + "/disposition-consents", body, 200).path("donation");
        assertThat(d.path("allocatedAmount").asInt()).isEqualTo(60);
        assertThat(d.path("refundDue").asBoolean()).isTrue();
        JsonNode summary = api(reader, "GET", campaignsPath() + "/" + target.path("id").asLong() + "/summary", null, 200);
        assertThat(summary.path("allocationIn").asInt()).isEqualTo(60);
        assertThat(summary.path("originalReceived").asInt()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from donation_bank_transactions where donation_id=?", Long.class, d.path("id").asLong())).isEqualTo(1);
        refundRequest(d, 40);
    }

    @Test
    void legacyFinanceCannotBePromotedOrAddedToMvpSummary() throws Exception {
        Donation legacy = donations.saveAndFlush(Donation.builder().clan(clan).donor(reader).amount(BigDecimal.TEN)
                .currency("VND").status(DonationStatus.SUCCESS).recordOrigin(DonationRecordOrigin.LEGACY_UNRECONCILED).build());
        JsonNode d = api(reader, "GET", "/api/v1/donations/" + legacy.getId(), null, 200);
        assertThat(d.path("confirmedAmount").isMissingNode() || d.path("confirmedAmount").isNull()).isTrue();
        api(owner, "POST", dp(d) + "/reviews", command(d).put("decision", "REJECT_CLAIM"), 409);
    }
}
