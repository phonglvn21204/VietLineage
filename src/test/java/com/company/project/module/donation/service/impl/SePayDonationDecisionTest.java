package com.company.project.module.donation.service.impl;

import com.company.project.common.integration.sepay.SePayIncomingTransaction;
import com.company.project.common.time.BusinessTime;
import com.company.project.module.donation.entity.SePayBankEvent;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.entity.DonationPaymentIntent;
import com.company.project.module.donation.enums.ProviderReceiptResult;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.mapper.SePayBankEventMapper;
import com.company.project.module.donation.model.RefundProcessingResult;
import com.company.project.module.donation.repository.DonationPaymentIntentRepository;
import com.company.project.module.donation.repository.SePayBankEventRepository;
import com.company.project.module.donation.service.DonationProviderReceiptService;
import com.company.project.module.donation.service.DonationSandboxRefundService;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.donation.support.SePayBankHubProperties;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.math.BigDecimal;
import java.util.Optional;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SePayDonationDecisionTest {
    private static final String CODE_A = "VL1234567890123456";
    private static final String CODE_B = "VL6543210987654321";
    private final SePayBankEventRepository events = mock(SePayBankEventRepository.class);
    private final DonationPaymentIntentRepository intents = mock(DonationPaymentIntentRepository.class);
    private final DonationSandboxRefundService refunds = mock(DonationSandboxRefundService.class);
    private final DonationProviderReceiptService receipts = mock(DonationProviderReceiptService.class);
    private final SePayBankHubProperties properties = mock(SePayBankHubProperties.class);
    private final EntityManager em = mock(EntityManager.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final SePayDonationServiceImpl service = new SePayDonationServiceImpl(events, intents,
            receipts, mock(DonationAuthorization.class), properties,
            mock(SePayBankEventMapper.class), em, manager, refunds);
    private SePayBankEvent event;

    @BeforeEach
    void setup() {
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(properties.isEnabled()).thenReturn(true);
        when(properties.getEnvironment()).thenReturn("SANDBOX");
        event = SePayBankEvent.builder().id(1L).environment("SANDBOX").status("RECEIVED")
                .transferType("credit").amount(BigDecimal.TEN).content("ordinary transfer")
                .transactionId("transaction-1").bankAccountXid("account-xid")
                .bankOccurredAt(LocalDateTime.now()).build();
        when(events.lockId(1L)).thenReturn(Optional.of(1L));
        when(events.findById(1L)).thenReturn(Optional.of(event));
    }

    @ParameterizedTest
    @ValueSource(strings = {"wrong-environment", "terminal", "zero-credit", "debit", "zero-debit", "missing-code",
            "ambiguous-code", "unknown-code"})
    void intakeClassifiesOnlyEligibleSingleCodeCredits(String scenario) {
        switch (scenario) {
            case "wrong-environment" -> event.setEnvironment("LIVE");
            case "terminal" -> event.setStatus("CONFIRMED");
            case "zero-credit" -> event.setAmount(BigDecimal.ZERO);
            case "debit" -> event.setTransferType("debit");
            case "zero-debit" -> {
                event.setTransferType("debit");
                event.setAmount(BigDecimal.ZERO);
            }
            case "missing-code" -> event.setContent("no matching code");
            case "ambiguous-code" -> event.setContent(CODE_A + " " + CODE_B);
            case "unknown-code" -> event.setContent("payment " + CODE_A.toLowerCase());
            default -> throw new IllegalArgumentException(scenario);
        }

        service.process(1L);

        String expected = switch (scenario) {
            case "wrong-environment" -> "RECEIVED";
            case "terminal" -> "CONFIRMED";
            case "zero-credit", "debit", "zero-debit" -> "IGNORED";
            default -> "REVIEW_REQUIRED";
        };
        assertThat(event.getStatus()).isEqualTo(expected);
        if (scenario.equals("missing-code") || scenario.equals("ambiguous-code") || scenario.equals("unknown-code")) {
            assertThat(event.getReason()).isEqualTo(switch (scenario) {
                case "missing-code" -> "MISSING_PAYMENT_CODE";
                case "ambiguous-code" -> "AMBIGUOUS_PAYMENT_CODE";
                default -> "UNKNOWN_PAYMENT_CODE";
            });
        }
        if (scenario.equals("unknown-code")) {
            verify(intents).findByPaymentCode(CODE_A);
        } else {
            verifyNoInteractions(intents);
        }
    }

    @Test
    void sandboxRefundMayRemainPendingOrCompleteFromProviderResult() {
        event.setTransferType("debit");
        when(refunds.process(event)).thenReturn(new RefundProcessingResult("RECEIVED", "REFUND_AWAITING_BANK_TIME"));
        service.process(1L);
        assertThat(event.getStatus()).isEqualTo("RECEIVED");
        assertThat(event.getReason()).isEqualTo("REFUND_AWAITING_BANK_TIME");

        when(refunds.process(event)).thenReturn(new RefundProcessingResult("CONFIRMED", "SANDBOX_REFUND_CONFIRMED"));
        service.process(1L);
        assertThat(event.getStatus()).isEqualTo("CONFIRMED");
        assertThat(event.getProcessedAt()).isNotNull();
        verifyNoInteractions(intents);
    }

    @Test
    void disabledGatewayCannotProcessQueuedEvent() {
        when(properties.isEnabled()).thenReturn(false);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.process(1L))
                .isInstanceOf(com.company.project.module.donation.exception.DonationException.class);
        assertThat(event.getAttempts()).isZero();
    }

    @Test
    void retryBudgetChecksPendingBeforeRecoverableClockErrors() {
        when(events.pending("SANDBOX", PageRequest.of(0, 1))).thenReturn(java.util.List.of(1L));
        assertThat(service.retryPending(0)).isEqualTo(1);
        assertThat(event.getStatus()).isEqualTo("REVIEW_REQUIRED");

        when(events.pending("SANDBOX", PageRequest.of(0, 2))).thenReturn(java.util.List.of());
        when(events.recoverableClockErrors(eq("SANDBOX"), any(), eq(PageRequest.of(0, 2))))
                .thenReturn(java.util.List.of(1L));
        assertThat(service.retryPending(2)).isEqualTo(1);
    }

    @Test
    void inboxReplayAcceptsOnlyTheSameProviderPayloadDigest() {
        var incoming = incoming("digest-a");
        event.setPayloadDigest("digest-a");
        when(events.findByEnvironmentAndBankAccountXidAndTransactionId("SANDBOX", "account-xid", "transaction-1"))
                .thenReturn(Optional.of(event));
        assertThat(service.receive(incoming)).isEqualTo(1L);
        assertThatThrownBy(() -> service.receive(incoming("digest-b"))).isInstanceOf(DonationException.class);
    }

    @Test
    void concurrentInboxInsertRechecksTheCommittedProviderDigest() {
        event.setPayloadDigest("digest-a");
        when(events.findByEnvironmentAndBankAccountXidAndTransactionId("SANDBOX", "account-xid", "transaction-1"))
                .thenReturn(Optional.empty(), Optional.of(event), Optional.empty(), Optional.empty());
        when(events.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("unique transaction"));

        assertThat(service.receive(incoming("digest-a"))).isEqualTo(1L);
        assertThatThrownBy(() -> service.receive(incoming("digest-a")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void newProviderReceiptIsPersistedBeforeProcessing() {
        when(events.saveAndFlush(any())).thenAnswer(call -> {
            SePayBankEvent saved = call.getArgument(0);
            saved.setId(11L);
            return saved;
        });
        assertThat(service.receive(incoming("digest-a"))).isEqualTo(11L);
    }

    @Test
    void disabledGatewayDoesNotRetryBankEvents() {
        when(properties.isEnabled()).thenReturn(false);
        assertThat(service.retryPending(10)).isZero();
        verifyNoInteractions(intents);
    }

    @Test
    void paymentCodeMustBelongToTheSameEnvironmentAccountAndReceiver() {
        event.setContent(CODE_A);
        DonationPaymentIntent intent = intent();
        when(intents.findByPaymentCode(CODE_A)).thenReturn(Optional.of(intent));
        var cases = java.util.List.of(
                DonationPaymentIntent.builder().environment("LIVE").bankAccountXid("account-xid")
                        .accountNumber("12345").donation(Donation.builder().id(6L).build()).build(),
                DonationPaymentIntent.builder().environment("SANDBOX").bankAccountXid("other-xid")
                        .accountNumber("12345").donation(Donation.builder().id(6L).build()).build(),
                DonationPaymentIntent.builder().environment("SANDBOX").bankAccountXid("account-xid")
                        .accountNumber("other-number").donation(Donation.builder().id(6L).build()).build());
        event.setBankAccountXid("account-xid");
        event.setAccountNumber("12345");
        for (DonationPaymentIntent mismatched : cases) {
            when(intents.findByPaymentCode(CODE_A)).thenReturn(Optional.of(mismatched));
            event.setStatus("RECEIVED");
            service.process(1L);
            assertThat(event.getReason()).isEqualTo("ACCOUNT_MISMATCH");
        }
    }

    @Test
    void receiptDecisionMapsConfirmedReplayAndReviewStates() {
        event.setContent(CODE_A);
        event.setBankAccountXid("account-xid");
        event.setAccountNumber("12345");
        when(intents.findByPaymentCode(CODE_A)).thenReturn(Optional.of(intent()));
        for (ProviderReceiptResult result : new ProviderReceiptResult[]{
                ProviderReceiptResult.CONFIRMED, ProviderReceiptResult.ALREADY_CONFIRMED,
                ProviderReceiptResult.INVALID_BANK_TIME}) {
            when(receipts.confirm(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                    org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                    org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                    org.mockito.ArgumentMatchers.any())).thenReturn(result);
            event.setStatus("RECEIVED");
            service.process(1L);
            assertThat(event.getStatus()).isEqualTo(result == ProviderReceiptResult.INVALID_BANK_TIME
                    ? "REVIEW_REQUIRED" : "CONFIRMED");
            assertThat(event.getReason()).isEqualTo(result.name());
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void ownerReviewChecksAccountScopeVersionAndReviewStateBeforeIgnoring() {
        TypedQuery<Long> query = mock(TypedQuery.class);
        when(em.createQuery(org.mockito.ArgumentMatchers.anyString(), eq(Long.class))).thenReturn(query);
        when(query.setParameter(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(query);
        when(query.getSingleResult()).thenReturn(0L, 1L, 1L, 1L, 1L);
        event.setStatus("REVIEW_REQUIRED");

        assertThatThrownBy(() -> service.review(3L, 2L, 1L, 0, null, "IGNORE", "owner review"))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> service.review(3L, 2L, 1L, 1, null, "IGNORE", "owner review"))
                .isInstanceOf(DonationException.class);
        event.setStatus("CONFIRMED");
        assertThatThrownBy(() -> service.review(3L, 2L, 1L, 0, null, "IGNORE", "owner review"))
                .isInstanceOf(DonationException.class);
        event.setStatus("REVIEW_REQUIRED");
        assertThatThrownBy(() -> service.review(3L, 2L, 1L, 0, null, "INVALID", "owner review"))
                .isInstanceOf(DonationException.class);
        service.review(3L, 2L, 1L, 0, null, "IGNORE", "owner review");
        assertThat(event.getStatus()).isEqualTo("IGNORED");
        assertThat(event.getReason()).isEqualTo("OWNER_DISMISSED");
        assertThat(event.getReviewedById()).isEqualTo(3L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void ownerMatchRequiresDonationIdCreditAndSameClan() {
        TypedQuery<Long> query = mock(TypedQuery.class);
        when(em.createQuery(org.mockito.ArgumentMatchers.anyString(), eq(Long.class))).thenReturn(query);
        when(query.setParameter(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(query);
        when(query.getSingleResult()).thenReturn(1L);
        event.setStatus("REVIEW_REQUIRED");

        assertThatThrownBy(() -> service.review(3L, 2L, 1L, 0, null, "MATCH", "review"))
                .isInstanceOf(DonationException.class);
        event.setTransferType("debit");
        assertThatThrownBy(() -> service.review(3L, 2L, 1L, 0, 6L, "MATCH", "review"))
                .isInstanceOf(DonationException.class);
        event.setTransferType("credit");
        Donation foreign = Donation.builder().id(6L).clan(Clan.builder().id(9L).build()).build();
        when(intents.findByDonationId(6L)).thenReturn(Optional.of(
                DonationPaymentIntent.builder().donation(foreign).build()));
        assertThatThrownBy(() -> service.review(3L, 2L, 1L, 0, 6L, "MATCH", "review"))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void ownerCanMatchAReviewedCreditToAnIntentInTheSameClan() {
        TypedQuery<Long> query = mock(TypedQuery.class);
        when(em.createQuery(org.mockito.ArgumentMatchers.anyString(), eq(Long.class))).thenReturn(query);
        when(query.setParameter(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(query);
        when(query.getSingleResult()).thenReturn(1L);
        event.setStatus("REVIEW_REQUIRED");
        event.setAccountNumber("12345");
        Donation donation = Donation.builder().id(6L).clan(Clan.builder().id(2L).build()).build();
        when(intents.findByDonationId(6L)).thenReturn(Optional.of(DonationPaymentIntent.builder()
                .donation(donation).environment("SANDBOX").bankAccountXid("account-xid")
                .accountNumber("12345").build()));
        when(receipts.confirm(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any())).thenReturn(ProviderReceiptResult.CONFIRMED);

        service.review(3L, 2L, 1L, 0, 6L, "MATCH", "matched by owner");

        assertThat(event.getStatus()).isEqualTo("CONFIRMED");
        assertThat(event.getDonationId()).isEqualTo(6L);
        assertThat(event.getReviewReason()).isEqualTo("matched by owner");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @ValueSource(strings = {"reviewed", "review-reason", "no-donation", "future", "no-intent",
            "before-issue", "after-expiry"})
    void clockRecoveryOnlyReopensUnreviewedReceiptsInsideIntentWindow(String scenario) {
        LocalDateTime now = BusinessTime.nowVietnam();
        event.setStatus("REVIEW_REQUIRED");
        event.setReason("INVALID_BANK_TIME");
        event.setDonationId(6L);
        event.setBankOccurredAt(now.minusMinutes(1));
        DonationPaymentIntent intent = DonationPaymentIntent.builder().issuedAt(now.minusMinutes(10))
                .expiresAt(now.plusMinutes(10)).build();
        when(intents.findByDonationId(6L)).thenReturn(Optional.of(intent));
        switch (scenario) {
            case "reviewed" -> event.setReviewedById(3L);
            case "review-reason" -> event.setReviewReason("manual review");
            case "no-donation" -> event.setDonationId(null);
            case "future" -> event.setBankOccurredAt(now.plusMinutes(10));
            case "no-intent" -> when(intents.findByDonationId(6L)).thenReturn(Optional.empty());
            case "before-issue" -> event.setBankOccurredAt(now.minusMinutes(11));
            case "after-expiry" -> intent = DonationPaymentIntent.builder().issuedAt(now.minusMinutes(10))
                    .expiresAt(now.minusMinutes(2)).build();
            default -> throw new IllegalArgumentException(scenario);
        }
        if (scenario.equals("after-expiry")) {
            when(intents.findByDonationId(6L)).thenReturn(Optional.of(intent));
        }

        service.process(1L);

        assertThat(event.getStatus()).isEqualTo("REVIEW_REQUIRED");
        assertThat(event.getAttempts()).isZero();
    }

    private DonationPaymentIntent intent() {
        return DonationPaymentIntent.builder().environment("SANDBOX").bankAccountXid("account-xid")
                .accountNumber("12345").donation(Donation.builder().id(6L).build()).build();
    }

    private SePayIncomingTransaction incoming(String digest) {
        return new SePayIncomingTransaction("account-xid", "transaction-1", "BANK", "12345", null,
                CODE_A, CODE_A, "credit", BigDecimal.TEN, null, LocalDateTime.now(), digest);
    }
}
