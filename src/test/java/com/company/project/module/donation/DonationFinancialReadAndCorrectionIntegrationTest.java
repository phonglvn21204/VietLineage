package com.company.project.module.donation;

import com.company.project.common.time.BusinessTime;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.entity.DonationPaymentIntent;
import com.company.project.module.donation.entity.SePayBankEvent;
import com.company.project.module.donation.enums.DonationRecordOrigin;
import com.company.project.module.donation.enums.DonationStatus;
import com.company.project.module.donation.enums.ProviderReceiptResult;
import com.company.project.module.donation.repository.DonationPaymentIntentRepository;
import com.company.project.module.donation.repository.SePayBankEventRepository;
import com.company.project.module.donation.service.DonationProviderReceiptService;
import com.company.project.module.donation.support.DonationPaymentEligibility.EligibleAccount;
import com.company.project.module.donation.support.SePayBankAccountAccess;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** HTTP/H2 business outcomes; immutable intent fixtures are inserted, never rewritten to simulate expiry. */
class DonationFinancialReadAndCorrectionIntegrationTest extends DonationFinancialFixture {
    @MockBean
    private SePayBankAccountAccess paymentEligibility;
    @Autowired
    private DonationPaymentIntentRepository intents;
    @Autowired
    private SePayBankEventRepository bankEvents;
    @Autowired
    private DonationProviderReceiptService providerReceipts;

    @Test
    void ownerCanInspectTheDonationButCannotReadAnotherDonorsTransferInstructions() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        Map<String, Object> before = financialState(d);

        assertThat(api(owner, "GET", dp(d), null, 200).path("id").asLong()).isEqualTo(d.path("id").asLong());
        denied(owner, "GET", dp(d) + "/transfer-instructions", null, 403, "ACCESS_DENIED");

        assertThat(financialState(d)).isEqualTo(before);
    }

    @Test
    void aLegacyDonorCannotObtainTransferInstructionsWithoutACampaign() throws Exception {
        Donation legacy = donations.saveAndFlush(Donation.builder().clan(clan).donor(reader).amount(BigDecimal.TEN)
                .currency("VND").status(DonationStatus.SUCCESS).recordOrigin(DonationRecordOrigin.LEGACY_UNRECONCILED).build());
        JsonNode d = api(reader, "GET", "/api/v1/donations/" + legacy.getId(), null, 200);
        Map<String, Object> before = financialState(d);

        denied(reader, "GET", dp(d) + "/transfer-instructions", null, 403, "ACCESS_DENIED");

        assertThat(financialState(d)).isEqualTo(before);
        assertThat(intents.findByDonationId(legacy.getId())).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"SUCCESS", "FAILED"})
    void decidedClaimsCannotIssueNewPaymentInstructions(String status) throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        d = status.equals("SUCCESS") ? confirm(d, 100, UUID.randomUUID().toString()).path("donation")
                : api(owner, "POST", dp(d) + "/reviews", command(d).put("decision", "REJECT_CLAIM"), 200).path("donation");
        Map<String, Object> before = financialState(d);

        denied(reader, "GET", dp(d) + "/transfer-instructions", null, 409, "DONATION_STATE_CONFLICT");

        assertThat(saved(d).getStatus().name()).isEqualTo(status);
        assertThat(financialState(d)).isEqualTo(before);
    }

    @Test
    void enablingLinkedPaymentsDoesNotInventAnIntentForAnOlderManualClaim() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        assertThat(intents.findByDonationId(d.path("id").asLong())).isEmpty();
        linkedAccount("SANDBOX", "synthetic-account");
        Map<String, Object> before = financialState(d);

        denied(reader, "GET", dp(d) + "/transfer-instructions", null, 409, "DONATION_STATE_CONFLICT");

        assertThat(financialState(d)).isEqualTo(before);
        assertThat(saved(d).getStatus()).isEqualTo(DonationStatus.PENDING);
    }

    @ParameterizedTest
    @CsvSource({"LIVE,synthetic-account", "SANDBOX,replacement-account"})
    void aChangedLinkedEnvironmentOrAccountCannotReuseTheOriginalInstructions(String environment, String account) throws Exception {
        linkedAccount("SANDBOX", "synthetic-account");
        JsonNode d = pending(reader, campaign(), 100);
        Map<String, Object> before = financialState(d);
        linkedAccount(environment, account);

        denied(reader, "GET", dp(d) + "/transfer-instructions", null, 409, "DONATION_STATE_CONFLICT");

        assertThat(financialState(d)).isEqualTo(before);
        DonationPaymentIntent original = intents.findByDonationId(d.path("id").asLong()).orElseThrow();
        assertThat(original.getEnvironment()).isEqualTo("SANDBOX");
        assertThat(original.getBankAccountXid()).isEqualTo("synthetic-account");
    }

    @Test
    void expiredInstructionsStayPendingWithoutExtendingOrReplacingTheIntent() throws Exception {
        JsonNode c = campaign();
        JsonNode d = pending(reader, c, 100);
        linkedAccount("SANDBOX", "synthetic-account");
        LocalDateTime issued = BusinessTime.nowVietnam().withNano(0).minusHours(2);
        tx(() -> {
            Donation saved = donations.findById(d.path("id").asLong()).orElseThrow();
            intents.saveAndFlush(DonationPaymentIntent.builder().donation(saved).fundAccountVersion(saved.getFundAccountVersion())
                    .environment("SANDBOX").bankAccountXid("synthetic-account").bankCode("MB")
                    .accountNumber("000123456789").holderName("Synthetic holder").paymentCode(paymentCode())
                    .amount(BigDecimal.valueOf(100)).issuedAt(issued).expiresAt(issued.plusMinutes(30)).status("PENDING").build());
        });
        Map<String, Object> before = financialState(d);

        denied(reader, "GET", dp(d) + "/transfer-instructions", null, 409, "DONATION_STATE_CONFLICT");

        assertThat(financialState(d)).isEqualTo(before);
        assertThat(saved(d).getStatus()).isEqualTo(DonationStatus.PENDING);
        assertThat(intents.findByDonationId(d.path("id").asLong()).orElseThrow().getExpiresAt()).isEqualTo(issued.plusMinutes(30));
    }

    @ParameterizedTest
    @ValueSource(strings = {"reference", "time"})
    void providerReceiptConsentMustIdentifyThePersistedTransactionAndExactBankTime(String mismatch) throws Exception {
        linkedAccount("SANDBOX", "synthetic-account");
        JsonNode d = pending(reader, campaign(), 100);
        SePayBankEvent event = receiveProviderPayment(d);
        d = current(d);
        ObjectNode body = command(d).put("amount", 80).put("bankReference", event.getTransactionId())
                .put("bankOccurredAt", bankTime(event.getBankOccurredAt()));
        if (mismatch.equals("reference")) {
            body.put("bankReference", event.getTransactionId() + "-other");
        } else {
            body.put("bankOccurredAt", bankTime(event.getBankOccurredAt().minusSeconds(1)));
        }
        Map<String, Object> before = financialState(d);

        denied(reader, "POST", dp(d) + "/amount-consents", body, 400, "INVALID_DONATION_REFERENCE");

        assertThat(financialState(d)).isEqualTo(before);
        assertThat(saved(d).getConfirmedAmount()).isEqualByComparingTo("100");
    }

    @Test
    void disablingLinkedPaymentsDoesNotEraseTheProviderBasisOfAnExistingCampaignSummary() throws Exception {
        linkedAccount("SANDBOX", "synthetic-account");
        JsonNode c = campaign();
        JsonNode d = pending(reader, c, 100);
        receiveProviderPayment(d);
        when(paymentEligibility.enabled()).thenReturn(false);
        Map<String, Object> before = financialState(d);

        JsonNode summary = api(reader, "GET", campaignsPath() + "/" + c.path("id").asLong() + "/summary", null, 200);

        assertThat(summary.path("basis").asText()).isEqualTo("RECORDED_RECEIPTS_NOT_BANK_BALANCE");
        assertThat(summary.path("originalReceived").asInt()).isEqualTo(100);
        assertThat(summary.path("netRecordedReceived").asInt()).isEqualTo(100);
        assertThat(summary.path("purposeRecordedAmount").asInt()).isEqualTo(100);
        assertThat(summary.path("completedRefund").asInt()).isZero();
        assertThat(summary.path("allocationIn").asInt()).isZero();
        assertThat(summary.path("allocationOut").asInt()).isZero();
        assertThat(summary.path("refundReserved").asInt()).isZero();
        assertThat(financialState(d)).isEqualTo(before);
    }

    @ParameterizedTest
    @CsvSource({"0,FAILED", "130,SUCCESS"})
    void zeroOrIncreasedCorrectionNeedsOwnerAuthorityAndPreservesTheOriginalReceipt(int amount, String status) throws Exception {
        JsonNode d = received(100);
        long id = d.path("id").asLong();
        String reference = jdbc.queryForObject("select reference_value from donation_bank_transactions where donation_id=?",
                String.class, id);
        JsonNode proof = proof(d, "ADJUSTMENT", null);
        JsonNode consent = api(reader, "POST", dp(d) + "/amount-consents", command(d).put("amount", amount)
                .put("bankReference", reference).put("bankOccurredAt", "2026-01-01T12:00:00"), 200);
        d = consent.path("donation");
        ObjectNode body = command(d).put("correctedAmount", amount).put("proofId", proof.path("id").asLong())
                .put("mismatchConsentId", consent.at("/entry/id").asLong());
        Map<String, Object> before = financialState(d);

        denied(reader, "POST", dp(d) + "/adjustments", body, 403, "ACCESS_DENIED");
        assertThat(financialState(d)).isEqualTo(before);
        JsonNode corrected = api(owner, "POST", dp(d) + "/adjustments", body, 200);

        assertThat(corrected.at("/donation/status").asText()).isEqualTo(status);
        assertThat(corrected.at("/donation/version").asLong()).isEqualTo(d.path("version").asLong() + 1);
        assertThat(corrected.at("/donation/declaredAmount").asInt()).isEqualTo(100);
        assertThat(corrected.at("/donation/confirmedAmount").asInt()).isEqualTo(amount);
        assertThat(corrected.at("/donation/refundedAmount").asInt()).isZero();
        assertThat(corrected.at("/donation/reservedRefundAmount").asInt()).isZero();
        assertThat(corrected.at("/donation/allocatedAmount").asInt()).isZero();
        assertThat(corrected.at("/entry/kind").asText()).isEqualTo("ADJUST");
        assertThat(corrected.at("/entry/previousAmount").asInt()).isEqualTo(100);
        assertThat(corrected.at("/entry/amount").asInt()).isEqualTo(amount);
        Donation persisted = saved(d);
        assertThat(persisted.getStatus().name()).isEqualTo(status);
        assertThat(persisted.getVersion()).isEqualTo(d.path("version").asLong() + 1);
        assertThat(persisted.getAmount()).isEqualByComparingTo("100");
        assertThat(persisted.getConfirmedAmount()).isEqualByComparingTo(BigDecimal.valueOf(amount));
        assertThat(persisted.getRefundedAmount()).isEqualByComparingTo("0");
        assertThat(persisted.getReservedRefundAmount()).isEqualByComparingTo("0");
        assertThat(persisted.getAllocatedAmount()).isEqualByComparingTo("0");
        assertThat(jdbc.queryForList("select * from donation_bank_transactions where donation_id=? order by id", id))
                .isEqualTo(before.get("donation_bank_transactions"));
        assertThat(jdbc.queryForObject("select count(*) from donation_financial_entries where donation_id=? and kind='ADJUST'",
                Long.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select amount from donation_bank_transactions where donation_id=?",
                BigDecimal.class, id)).isEqualByComparingTo("100");
    }

    @ParameterizedTest
    @ValueSource(strings = {"source", "target"})
    void changingPurposeRejectsEitherStaleCampaignVersionWithoutAllocatingMoney(String stale) throws Exception {
        JsonNode account = account();
        JsonNode source = campaign(account, null);
        JsonNode target = campaign(account, null);
        JsonNode d = confirm(pending(reader, source, 100), 100, UUID.randomUUID().toString()).path("donation");
        JsonNode cancelled = api(owner, "POST", campaignsPath() + "/" + source.path("id").asLong() + "/cancel",
                Map.of("expectedVersion", source.path("version").asLong(), "reason", "Synthetic cancellation"), 200);
        ObjectNode body = command(d).put("choice", "CHANGE_PURPOSE").put("amount", 60)
                .put("targetCampaignId", target.path("id").asLong())
                .put("expectedCampaignVersion", cancelled.path("version").asLong())
                .put("expectedTargetCampaignVersion", target.path("version").asLong());
        if (stale.equals("source")) {
            body.put("expectedCampaignVersion", source.path("version").asLong());
        } else {
            api(owner, "PATCH", campaignsPath() + "/" + target.path("id").asLong(),
                    Map.of("expectedVersion", target.path("version").asLong(), "supportContact", "Updated synthetic contact"), 200);
        }
        Map<String, Object> before = financialState(d);
        var campaignsBefore = jdbc.queryForList("select * from donation_campaigns where clan_id=? order by id", clan.getId());

        denied(reader, "POST", dp(d) + "/disposition-consents", body, 409, "DONATION_VERSION_CONFLICT");

        assertThat(financialState(d)).isEqualTo(before);
        assertThat(saved(d).getAllocatedAmount()).isEqualByComparingTo("0");
        assertThat(jdbc.queryForList("select * from donation_campaigns where clan_id=? order by id", clan.getId()))
                .isEqualTo(campaignsBefore);
    }

    @Test
    void choosingRefundForACancelledPurposeRecordsConsentWithoutTransferringOrReservingMoney() throws Exception {
        JsonNode c = campaign();
        JsonNode d = confirm(pending(reader, c, 100), 100, UUID.randomUUID().toString()).path("donation");
        api(owner, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/cancel",
                Map.of("expectedVersion", c.path("version").asLong(), "reason", "Synthetic cancellation"), 200);
        ObjectNode body = command(d).put("choice", "REFUND");
        Map<String, Object> before = financialState(d);

        denied(owner, "POST", dp(d) + "/disposition-consents", body, 403, "ACCESS_DENIED");
        assertThat(financialState(d)).isEqualTo(before);
        JsonNode result = api(reader, "POST", dp(d) + "/disposition-consents", body, 200);

        assertThat(result.at("/entry/kind").asText()).isEqualTo("REFUND_CHOICE");
        assertThat(result.at("/donation/status").asText()).isEqualTo("SUCCESS");
        assertThat(result.at("/donation/refundDue").asBoolean()).isTrue();
        assertThat(result.at("/donation/confirmedAmount").asInt()).isEqualTo(100);
        assertThat(result.at("/donation/refundedAmount").asInt()).isZero();
        assertThat(result.at("/donation/reservedRefundAmount").asInt()).isZero();
        assertThat(result.at("/donation/allocatedAmount").asInt()).isZero();
        Map<String, Object> after = financialState(d);
        assertThat(after.get("donation_bank_transactions")).isEqualTo(before.get("donation_bank_transactions"));
        assertThat(after.get("donation_refund_requests")).isEqualTo(before.get("donation_refund_requests"));
        Donation persisted = saved(d);
        assertThat(persisted.getVersion()).isEqualTo(d.path("version").asLong() + 1);
        assertThat(persisted.getStatus()).isEqualTo(DonationStatus.SUCCESS);
        assertThat(persisted.getConfirmedAmount()).isEqualByComparingTo("100");
        assertThat(persisted.getRefundedAmount()).isEqualByComparingTo("0");
        assertThat(persisted.getReservedRefundAmount()).isEqualByComparingTo("0");
        assertThat(persisted.getAllocatedAmount()).isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject("select count(*) from donation_financial_entries "
                + "where donation_id=? and kind='REFUND_CHOICE'", Long.class, d.path("id").asLong())).isEqualTo(1);
    }

    @Test
    void missingCampaignCannotCreateADonationJournalIntentOrCommand() throws Exception {
        JsonNode c = campaign();
        long missingId = Long.MAX_VALUE;
        var donationsBefore = jdbc.queryForList("select * from donations where clan_id=? order by id", clan.getId());
        var commandsBefore = jdbc.queryForList("select * from donation_commands where principal_id=? order by id", reader.getId());

        denied(reader, "POST", campaignsPath() + "/" + missingId + "/donations", claim(c, 100), 404, "RESOURCE_NOT_FOUND");

        assertThat(jdbc.queryForList("select * from donations where clan_id=? order by id", clan.getId())).isEqualTo(donationsBefore);
        assertThat(jdbc.queryForList("select * from donation_commands where principal_id=? order by id", reader.getId()))
                .isEqualTo(commandsBefore);
        assertThat(jdbc.queryForObject("select count(*) from donation_financial_entries e join donations d on d.id=e.donation_id where d.clan_id=?",
                Long.class, clan.getId())).isZero();
        assertThat(jdbc.queryForObject("select count(*) from donation_payment_intents i join donations d on d.id=i.donation_id where d.clan_id=?",
                Long.class, clan.getId())).isZero();
    }

    @Test
    void ownerLedgerPaginatesBothDonorsWithoutReturningAnotherClansDonation() throws Exception {
        JsonNode c = campaign();
        JsonNode first = pending(reader, c, 100);
        JsonNode second = pending(owner, c, 200);
        Clan otherClan = newClan(owner);
        Donation other = donations.saveAndFlush(Donation.builder().clan(otherClan).donor(owner).amount(BigDecimal.TEN)
                .currency("VND").status(DonationStatus.SUCCESS).recordOrigin(DonationRecordOrigin.LEGACY_UNRECONCILED).build());
        Map<String, Object> firstBefore = financialState(first);
        Map<String, Object> secondBefore = financialState(second);
        String path = "/api/v1/clans/" + clan.getId() + "/donations";

        JsonNode page0 = api(owner, "GET", path + "?page=0&size=1", null, 200);
        JsonNode page1 = api(owner, "GET", path + "?page=1&size=1", null, 200);

        assertThat(page0.path("totalElements").asLong()).isEqualTo(2);
        assertThat(page1.path("totalElements").asLong()).isEqualTo(2);
        assertThat(page0.path("content").size()).isEqualTo(1);
        assertThat(page1.path("content").size()).isEqualTo(1);
        assertThat(page0.at("/content/0/id").asLong()).isEqualTo(second.path("id").asLong()).isNotEqualTo(other.getId());
        assertThat(page1.at("/content/0/id").asLong()).isEqualTo(first.path("id").asLong()).isNotEqualTo(other.getId());
        assertThat(page0.at("/content/0/declaredAmount").asInt()).isEqualTo(200);
        assertThat(page1.at("/content/0/declaredAmount").asInt()).isEqualTo(100);
        denied(reader, "GET", path, null, 403, "ACCESS_DENIED");
        assertThat(financialState(first)).isEqualTo(firstBefore);
        assertThat(financialState(second)).isEqualTo(secondBefore);
    }

    private void linkedAccount(String environment, String xid) {
        when(paymentEligibility.enabled()).thenReturn(true);
        when(paymentEligibility.requireEligible(any(DonationCampaign.class)))
                .thenReturn(new EligibleAccount(environment, xid, "MB", "000123456789", "Synthetic holder"));
    }

    private SePayBankEvent receiveProviderPayment(JsonNode d) {
        DonationPaymentIntent intent = intents.findByDonationId(d.path("id").asLong()).orElseThrow();
        LocalDateTime time = BusinessTime.nowVietnam().withNano(0);
        SePayBankEvent event = bankEvents.saveAndFlush(SePayBankEvent.builder().environment(intent.getEnvironment())
                .bankAccountXid(intent.getBankAccountXid()).transactionId(UUID.randomUUID().toString()).gateway("MB")
                .accountNumber(intent.getAccountNumber()).paymentCode(intent.getPaymentCode()).content(intent.getPaymentCode())
                .transferType("credit").amount(BigDecimal.valueOf(100)).bankOccurredAt(time)
                .payloadDigest("0".repeat(64)).status("RECEIVED").build());
        assertThat(providerReceipts.confirm(d.path("id").asLong(), event.getId(), event.getEnvironment(),
                event.getBankAccountXid(), event.getTransactionId(), event.getAmount(), event.getBankOccurredAt()))
                .isEqualTo(ProviderReceiptResult.CONFIRMED);
        return event;
    }

    private void denied(User caller, String method, String path,
            Object body, int status, String code) throws Exception {
        FinanceResult result = finance(caller, method, path, body, body == null ? null : UUID.randomUUID().toString());
        assertThat(result.status()).isEqualTo(status);
        assertThat(result.body().path("errorCode").asText()).isEqualTo(code);
    }

    private Map<String, Object> financialState(JsonNode d) {
        long id = d.path("id").asLong();
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("donation", jdbc.queryForMap("select * from donations where id=?", id));
        for (String table : List.of("donation_financial_entries", "donation_bank_transactions", "donation_commands",
                "donation_refund_requests", "donation_payment_intents", "donation_proofs", "donation_proof_uploads",
                "donation_sepay_bank_events")) {
            state.put(table, jdbc.queryForList("select * from " + table + " where donation_id=? order by id", id));
        }
        state.put("notices", jdbc.queryForList("select * from donation_notices where donation_id=? order by id", id));
        state.put("notifications", jdbc.queryForList("select n.* from notifications n join donation_notices d "
                + "on d.notification_id=n.id where d.donation_id=? order by n.id", id));
        state.put("deliveries", jdbc.queryForList("select n.* from notification_deliveries n join donation_notices d "
                + "on d.notification_id=n.notification_id where d.donation_id=? order by n.id", id));
        return state;
    }

    private String bankTime(LocalDateTime time) {
        return time.format(DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss"));
    }

    private String paymentCode() {
        return "VL" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase(Locale.ROOT);
    }
}
