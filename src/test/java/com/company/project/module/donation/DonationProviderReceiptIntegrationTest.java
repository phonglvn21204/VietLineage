package com.company.project.module.donation;

import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.entity.DonationPaymentIntent;
import com.company.project.module.donation.entity.SePayBankEvent;
import com.company.project.module.donation.enums.DonationRecordOrigin;
import com.company.project.module.donation.enums.DonationStatus;
import com.company.project.module.donation.enums.ProviderReceiptResult;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.model.DonationWindow;
import com.company.project.module.donation.repository.DonationFinancialEntryRepository;
import com.company.project.module.donation.repository.DonationPaymentIntentRepository;
import com.company.project.module.donation.repository.SePayBankEventRepository;
import com.company.project.module.donation.service.DonationProviderReceiptService;
import com.company.project.module.donation.support.DonationNoticeWriter;
import com.company.project.module.donation.support.SePayBankAccountAccess;
import com.company.project.module.donation.support.DonationPaymentEligibility.EligibleAccount;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.test.util.AopTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

class DonationProviderReceiptIntegrationTest extends DonationFinancialFixture {
    @MockBean private SePayBankAccountAccess paymentEligibility;
    @SpyBean private DonationNoticeWriter noticeWriter;
    @Autowired private DonationPaymentIntentRepository intents;
    @Autowired private DonationFinancialEntryRepository entries;
    @Autowired private SePayBankEventRepository bankEvents;
    @Autowired private DonationProviderReceiptService providerReceipts;

    @BeforeEach
    void linkedPaymentAccount() {
        when(paymentEligibility.enabled()).thenReturn(true);
        when(paymentEligibility.requireEligible(any(DonationCampaign.class))).thenReturn(new EligibleAccount(
                "SANDBOX", "test-bank-xid", "MB", "000123456789", "Synthetic holder"));
    }

    @Test
    void oneProviderEventCannotCreditASecondDonation() throws Exception {
        JsonNode c = campaign();
        JsonNode first = pending(reader, c, 100);
        JsonNode second = pending(reader, c, 100);
        long secondId = second.path("id").asLong();
        var creation = entries.findByDonationIdAndResultVersion(secondId, 0).orElseThrow();
        assertThat(creation.getKind()).isEqualTo("CREATE_DONATION");
        assertThat(creation.getSource()).isEqualTo("MANUAL");
        assertThat(creation.getAmount()).isEqualByComparingTo("100");
        assertThat(creation.getProviderEventId()).isNull();
        assertThat(creation.getBankTransaction()).isNull();
        String journalSql = "select * from donation_financial_entries where donation_id=? order by id";
        var journalBefore = jdbc.queryForList(journalSql, secondId);
        assertThat(journalBefore).hasSize(1);
        SePayBankEvent event = event(first, BigDecimal.valueOf(100), now());
        assertThat(receive(first, event)).isEqualTo(ProviderReceiptResult.CONFIRMED);

        assertThat(receive(second, event)).isEqualTo(ProviderReceiptResult.DUPLICATE_TRANSACTION);

        assertPending(second);
        assertThat(intents.findByDonationId(second.path("id").asLong()).orElseThrow().getStatus()).isEqualTo("PENDING");
        assertThat(saved(first).getConfirmedAmount()).isEqualByComparingTo("100");
        assertThat(saved(first).getVersion()).isEqualTo(1);
        assertThat(bankEvents.findById(event.getId()).orElseThrow().getDonationId()).isEqualTo(first.path("id").asLong());
        assertThat(jdbc.queryForList(journalSql, secondId)).isEqualTo(journalBefore);
        assertThat(jdbc.queryForObject("select count(*) from donation_financial_entries where donation_id=? "
                + "and (kind='SEPAY_RECEIPT' or provider_event_id is not null or bank_transaction_id is not null)",
                Long.class, secondId)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from donation_financial_entries where provider_event_id=?",
                Long.class, event.getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from donation_bank_transactions where provider_event_id=?",
                Long.class, event.getId())).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"ENVIRONMENT,ACCOUNT_MISMATCH", "ACCOUNT_XID,ACCOUNT_MISMATCH", "ACCOUNT_NUMBER,ACCOUNT_MISMATCH",
            "AMOUNT,AMOUNT_MISMATCH", "TRANSACTION_ID,DUPLICATE_TRANSACTION", "DIRECTION,DUPLICATE_TRANSACTION"})
    void persistedBankEvidenceMustMatchTheIntentEvenWhenCallerArgumentsLookValid(
            String mismatch, ProviderReceiptResult expected) throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        DonationPaymentIntent intent = intents.findByDonationId(d.path("id").asLong()).orElseThrow();
        String transactionId = UUID.randomUUID().toString();
        LocalDateTime bankTime = now();
        var evidence = SePayBankEvent.builder().environment(intent.getEnvironment()).bankAccountXid(intent.getBankAccountXid())
                .transactionId(transactionId).gateway("MB").accountNumber(intent.getAccountNumber())
                .paymentCode(intent.getPaymentCode()).content(intent.getPaymentCode()).transferType("credit")
                .amount(BigDecimal.valueOf(100)).bankOccurredAt(bankTime).payloadDigest("0".repeat(64)).status("RECEIVED");
        switch (mismatch) {
            case "ENVIRONMENT" -> evidence.environment("LIVE");
            case "ACCOUNT_XID" -> evidence.bankAccountXid("different-provider-account");
            case "ACCOUNT_NUMBER" -> evidence.accountNumber("different-account-number");
            case "AMOUNT" -> evidence.amount(BigDecimal.valueOf(99));
            case "TRANSACTION_ID" -> evidence.transactionId(transactionId + "-other");
            case "DIRECTION" -> evidence.transferType("debit");
            default -> throw new IllegalArgumentException("Unknown evidence mismatch");
        }
        SePayBankEvent event = bankEvents.saveAndFlush(evidence.build());

        assertThat(providerReceipts.confirm(d.path("id").asLong(), event.getId(), intent.getEnvironment(),
                intent.getBankAccountXid(), transactionId, BigDecimal.valueOf(100), bankTime)).isEqualTo(expected);

        assertPending(d);
        assertThat(intents.findByDonationId(d.path("id").asLong()).orElseThrow().getStatus()).isEqualTo("PENDING");
        assertThat(bankEvents.findById(event.getId()).orElseThrow().getDonationId()).isNull();
        assertThat(entries.findFirstByProviderEventId(event.getId())).isEmpty();
    }

    @Test
    void claimAndRetryCreateOneIntentAndPrivateQrInstructions() throws Exception {
        JsonNode c = campaign();
        String path = campaignsPath() + "/" + c.path("id").asLong() + "/donations";
        String key = UUID.randomUUID().toString();
        JsonNode first = api(reader, "POST", path, claim(c, 125000), key, 201);
        assertThat(api(reader, "POST", path, claim(c, 125000), key, 201)).isEqualTo(first);
        JsonNode d = first.path("donation");
        DonationPaymentIntent intent = intents.findByDonationId(d.path("id").asLong()).orElseThrow();
        assertThat(intent.getPaymentCode()).matches("VL[A-Z0-9]{16}");
        assertThat(intent.getEnvironment()).isEqualTo("SANDBOX");
        assertThat(intent.getStatus()).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("select count(*) from donation_payment_intents where donation_id=?",
                Long.class, d.path("id").asLong())).isEqualTo(1);
        JsonNode instructions = api(reader, "GET", dp(d) + "/transfer-instructions", null, 200);
        assertThat(instructions.path("paymentCode").asText()).isEqualTo(intent.getPaymentCode());
        assertThat(instructions.path("transferContent").asText()).isEqualTo(intent.getPaymentCode());
        assertThat(instructions.path("amount").asInt()).isEqualTo(125000);
        assertThat(instructions.path("accountNumber").asText()).isEqualTo("000123456789");
        assertThat(instructions.path("qrUrl").asText()).startsWith("https://vietqr.app/img?")
                .contains("acc=000123456789", "amount=125000", "des=" + intent.getPaymentCode());
        assertThat(instructions.path("verificationBasis").asText()).isEqualTo("SEPAY_LINKED_ACCOUNT");
        api(newUser(), "GET", dp(d) + "/transfer-instructions", null, 404);
    }

    @Test
    void failedAccountEligibilityDoesNotCreateDonationOrIntent() throws Exception {
        JsonNode c = campaign();
        when(paymentEligibility.requireEligible(any(DonationCampaign.class))).thenThrow(DonationException.bankPolicyUnavailable());
        api(reader, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/donations", claim(c, 100), 409);
        assertThat(jdbc.queryForObject("select count(*) from donations where campaign_id=?", Long.class,
                c.path("id").asLong())).isZero();
    }

    @Test
    void providerReceiptIsAtomicAttributedToProviderAndIdempotentWithoutOwnerPrincipal() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        SePayBankEvent event = event(d, BigDecimal.valueOf(100), now());
        assertThat(receive(d, event)).isEqualTo(ProviderReceiptResult.CONFIRMED);
        assertThat(receive(d, event)).isEqualTo(ProviderReceiptResult.ALREADY_CONFIRMED);
        Donation current = saved(d);
        assertThat(current.getStatus()).isEqualTo(DonationStatus.SUCCESS);
        assertThat(current.getConfirmedAmount()).isEqualByComparingTo("100");
        assertThat(current.getVersion()).isEqualTo(1);
        assertThat(intents.findByDonationId(current.getId()).orElseThrow().getStatus()).isEqualTo("PAID");
        var entry = entries.findFirstByProviderEventId(event.getId()).orElseThrow();
        assertThat(entry.getActor()).isNull();
        assertThat(entry.getProof()).isNull();
        assertThat(entry.getSource()).isEqualTo("SEPAY");
        assertThat(entry.isSelfReviewed()).isFalse();
        assertThat(entry.getKind()).isEqualTo("SEPAY_RECEIPT");
        assertThat(jdbc.queryForObject("select recorded_by_id from donation_bank_transactions where provider_event_id=?",
                Long.class, event.getId())).isNull();
        assertThat(jdbc.queryForObject("select count(*) from donation_notices where entry_id=?",
                Long.class, entry.getId())).isEqualTo(1);
        assertThat(api(reader, "GET", campaignsPath() + "/" + d.path("campaignId").asLong() + "/summary", null, 200)
                .path("basis").asText()).isEqualTo("RECORDED_RECEIPTS_NOT_BANK_BALANCE");
    }

    @Test
    void autoClosedCampaignAcceptsOnlyReceiptsWithBankTimeBeforeItsCutoff() throws Exception {
        JsonNode c = campaign();
        JsonNode onTime = pending(reader, c, 100);
        JsonNode late = pending(reader, c, 100);
        LocalDateTime cutoff = LocalDateTime.now(DonationWindow.BUSINESS_ZONE).truncatedTo(ChronoUnit.MICROS);
        jdbc.update("update donation_campaigns set status='CLOSED', closed_at=?, auto_closed_cutoff=?,"
                + " version=version+1 where id=?", cutoff, cutoff, c.path("id").asLong());

        SePayBankEvent beforeCutoff = event(onTime, BigDecimal.valueOf(100), cutoff.minus(1, ChronoUnit.MICROS));
        SePayBankEvent atCutoff = event(late, BigDecimal.valueOf(100), cutoff);

        assertThat(receive(onTime, beforeCutoff)).isEqualTo(ProviderReceiptResult.CONFIRMED);
        assertThat(receive(late, atCutoff)).isEqualTo(ProviderReceiptResult.CAMPAIGN_CLOSED);
        assertPending(late);
    }

    @Test
    void wrongAccountEnvironmentAndAmountRemainPendingWithoutLedgerMutation() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        SePayBankEvent event = event(d, BigDecimal.valueOf(100), now());
        assertThat(providerReceipts.confirm(d.path("id").asLong(), event.getId(), "LIVE", event.getBankAccountXid(),
                event.getTransactionId(), event.getAmount(), event.getBankOccurredAt())).isEqualTo(ProviderReceiptResult.ACCOUNT_MISMATCH);
        assertThat(providerReceipts.confirm(d.path("id").asLong(), event.getId(), "SANDBOX", "other-account",
                event.getTransactionId(), event.getAmount(), event.getBankOccurredAt())).isEqualTo(ProviderReceiptResult.ACCOUNT_MISMATCH);
        assertThat(providerReceipts.confirm(d.path("id").asLong(), event.getId(), "SANDBOX", event.getBankAccountXid(),
                event.getTransactionId(), BigDecimal.valueOf(99), event.getBankOccurredAt())).isEqualTo(ProviderReceiptResult.AMOUNT_MISMATCH);
        assertPending(d);
    }

    @Test
    void expiredFutureAndPreIssueBankTimesRequireReview() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        DonationPaymentIntent intent = intents.findByDonationId(d.path("id").asLong()).orElseThrow();
        SePayBankEvent event = event(d, BigDecimal.valueOf(100), now());
        assertThat(providerReceipts.confirm(d.path("id").asLong(), event.getId(), "SANDBOX", event.getBankAccountXid(),
                event.getTransactionId(), event.getAmount(), now().plusHours(1))).isEqualTo(ProviderReceiptResult.INVALID_BANK_TIME);
        assertThat(providerReceipts.confirm(d.path("id").asLong(), event.getId(), "SANDBOX", event.getBankAccountXid(),
                event.getTransactionId(), event.getAmount(), intent.getIssuedAt().minusSeconds(1)))
                .isEqualTo(ProviderReceiptResult.INVALID_BANK_TIME);
        assertPending(d);

        Long oldId = seedExpiredIntent(d.path("campaignId").asLong());
        SePayBankEvent lateEvent = bankEvents.saveAndFlush(SePayBankEvent.builder().environment("SANDBOX")
                .bankAccountXid("test-bank-xid").transactionId(UUID.randomUUID().toString()).gateway("MB")
                .accountNumber("000123456789").content("Late synthetic payment").transferType("credit")
                .amount(BigDecimal.valueOf(100)).bankOccurredAt(now().minusMinutes(5))
                .payloadDigest("0".repeat(64)).status("RECEIVED").build());
        assertThat(providerReceipts.confirm(oldId, lateEvent.getId(), "SANDBOX", lateEvent.getBankAccountXid(),
                lateEvent.getTransactionId(), lateEvent.getAmount(), lateEvent.getBankOccurredAt())).isEqualTo(ProviderReceiptResult.EXPIRED);
        assertThat(donations.findById(oldId).orElseThrow().getStatus()).isEqualTo(DonationStatus.PENDING);
    }

    @Test
    void cancelledCampaignDoesNotAutoConfirmOrPretendRefund() throws Exception {
        JsonNode c = campaign();
        JsonNode d = pending(reader, c, 100);
        SePayBankEvent event = event(d, BigDecimal.valueOf(100), now());
        api(owner, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/cancel",
                Map.of("expectedVersion", c.path("version").asLong(), "reason", "Synthetic cancellation"), 200);
        assertThat(receive(d, event)).isEqualTo(ProviderReceiptResult.CAMPAIGN_CANCELLED);
        assertPending(d);
    }

    @Test
    void notificationFailureRollsBackReceiptIntentBankAndJournalBeforeRetry() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        SePayBankEvent event = event(d, BigDecimal.valueOf(100), now());
        DonationNoticeWriter noticeTarget = AopTestUtils.getUltimateTargetObject(noticeWriter);
        doThrow(new IllegalStateException("synthetic notice failure")).when(noticeTarget).financial(any());
        assertThatThrownBy(() -> receive(d, event)).isInstanceOf(IllegalStateException.class);
        assertPending(d);
        assertThat(intents.findByDonationId(d.path("id").asLong()).orElseThrow().getStatus()).isEqualTo("PENDING");
        doCallRealMethod().when(noticeTarget).financial(any());
        assertThat(receive(d, event)).isEqualTo(ProviderReceiptResult.CONFIRMED);
    }

    @Test
    void providerReceiptCanBeCorrectedWithFreshDonorConsentWithoutRewritingReceipt() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        SePayBankEvent event = event(d, BigDecimal.valueOf(100), now());
        assertThat(receive(d, event)).isEqualTo(ProviderReceiptResult.CONFIRMED);
        d = current(d);
        JsonNode proof = proof(d, "ADJUSTMENT", null);
        JsonNode consent = api(reader, "POST", dp(d) + "/amount-consents", command(d).put("amount", 80)
                .put("bankReference", event.getTransactionId()).put("bankOccurredAt",
                        event.getBankOccurredAt().format(DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss"))), 200);
        d = consent.path("donation");
        JsonNode corrected = api(owner, "POST", dp(d) + "/adjustments", command(d).put("correctedAmount", 80)
                .put("proofId", proof.path("id").asLong()).put("mismatchConsentId", consent.at("/entry/id").asLong()), 200);
        assertThat(corrected.at("/donation/confirmedAmount").asInt()).isEqualTo(80);
        assertThat(jdbc.queryForObject("select amount from donation_bank_transactions where provider_event_id=?",
                BigDecimal.class, event.getId())).isEqualByComparingTo("100");
        assertThat(jdbc.queryForObject("select count(*) from donation_bank_transactions where donation_id=?",
                Long.class, d.path("id").asLong())).isEqualTo(1);
    }

    private void assertPending(JsonNode d) {
        Donation current = saved(d);
        assertThat(current.getStatus()).isEqualTo(DonationStatus.PENDING);
        assertThat(current.getConfirmedAmount()).isEqualByComparingTo("0");
        assertThat(current.getVersion()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from donation_bank_transactions where donation_id=?",
                Long.class, d.path("id").asLong())).isZero();
    }

    private SePayBankEvent event(JsonNode d, BigDecimal amount, LocalDateTime bankTime) {
        DonationPaymentIntent intent = intents.findByDonationId(d.path("id").asLong()).orElseThrow();
        return bankEvents.saveAndFlush(SePayBankEvent.builder().environment("SANDBOX").bankAccountXid(intent.getBankAccountXid())
                .transactionId(UUID.randomUUID().toString()).gateway("MB").accountNumber(intent.getAccountNumber())
                .paymentCode(intent.getPaymentCode()).content(intent.getPaymentCode()).transferType("credit")
                .amount(amount).bankOccurredAt(bankTime).payloadDigest("0".repeat(64)).status("RECEIVED").build());
    }

    private ProviderReceiptResult receive(JsonNode d, SePayBankEvent event) {
        return providerReceipts.confirm(d.path("id").asLong(), event.getId(), event.getEnvironment(), event.getBankAccountXid(),
                event.getTransactionId(), event.getAmount(), event.getBankOccurredAt());
    }

    private Long seedExpiredIntent(Long campaignId) {
        final Long[] id = new Long[1];
        tx(() -> {
            var campaign = campaigns.findById(campaignId).orElseThrow();
            Donation d = donations.saveAndFlush(Donation.builder().donor(reader).clan(clan).campaign(campaign)
                    .fundAccountVersion(campaign.getFundAccountVersion()).recordOrigin(DonationRecordOrigin.MVP_RECORDED)
                    .amount(BigDecimal.valueOf(100)).currency("VND").status(DonationStatus.PENDING)
                    .confirmedAmount(BigDecimal.ZERO).refundedAmount(BigDecimal.ZERO).reservedRefundAmount(BigDecimal.ZERO)
                    .allocatedAmount(BigDecimal.ZERO).build());
            intents.saveAndFlush(DonationPaymentIntent.builder().donation(d).fundAccountVersion(campaign.getFundAccountVersion())
                    .environment("SANDBOX").bankAccountXid("test-bank-xid").bankCode("MB").accountNumber("000123456789")
                    .holderName("Synthetic holder").paymentCode("VL" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase())
                    .amount(BigDecimal.valueOf(100)).issuedAt(now().minusHours(2)).expiresAt(now().minusHours(1)).status("PENDING").build());
            id[0] = d.getId();
        });
        return id[0];
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(Instant.now(), DonationWindow.BUSINESS_ZONE).withNano(0);
    }
}
