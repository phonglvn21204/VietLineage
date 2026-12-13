package com.company.project.module.donation.service.impl;

import com.company.project.module.clan.entity.Clan;
import com.company.project.common.time.BusinessTime;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.entity.DonationRefundRequest;
import com.company.project.module.donation.entity.DonationSandboxRefund;
import com.company.project.module.donation.entity.SePayBankEvent;
import com.company.project.module.donation.repository.DonationBankTransactionRepository;
import com.company.project.module.donation.repository.DonationFinancialEntryRepository;
import com.company.project.module.donation.repository.DonationPaymentIntentRepository;
import com.company.project.module.donation.repository.DonationRefundRequestRepository;
import com.company.project.module.donation.repository.DonationRepository;
import com.company.project.module.donation.repository.DonationSandboxRefundRepository;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.donation.support.DonationFinancialAccess;
import com.company.project.module.donation.support.DonationNoticeWriter;
import com.company.project.module.donation.support.SePayBankAccountAccess;
import com.company.project.module.donation.support.SePayBankHubClient;
import com.company.project.module.donation.support.SePayBankHubProperties;
import com.company.project.module.eventfinance.support.EventFinanceGate;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DonationSandboxRefundSettlementDecisionTest {
    private static final String CODE = "RF1234567890123456";
    private final DonationSandboxRefundRepository attempts = mock(DonationSandboxRefundRepository.class);
    private final DonationRefundRequestRepository requests = mock(DonationRefundRequestRepository.class);
    private final DonationRepository donations = mock(DonationRepository.class);
    private final EventFinanceGate finance = mock(EventFinanceGate.class);
    private final EntityManager em = mock(EntityManager.class);
    private final DonationSandboxRefundServiceImpl service = new DonationSandboxRefundServiceImpl(
            mock(DonationAuthorization.class), mock(DonationFinancialAccess.class), attempts, requests,
            mock(DonationPaymentIntentRepository.class), donations, mock(DonationBankTransactionRepository.class),
            mock(DonationFinancialEntryRepository.class), mock(SePayBankAccountAccess.class),
            mock(SePayBankHubClient.class), mock(SePayBankHubProperties.class), mock(DonationNoticeWriter.class),
            em, mock(PlatformTransactionManager.class), finance);
    private DonationSandboxRefund attempt;
    private SePayBankEvent event;
    private DonationCampaign campaign;

    @BeforeEach
    void setup() {
        campaign = DonationCampaign.builder().id(5L).build();
        Donation donation = Donation.builder().id(6L).clan(Clan.builder().id(2L).build())
                .campaign(campaign).build();
        DonationRefundRequest request = DonationRefundRequest.builder().id(7L).donation(donation).build();
        attempt = DonationSandboxRefund.builder().id(8L).request(request).transferCode(CODE)
                .bankAccountXid("account-xid").accountNumber("12345").amount(BigDecimal.TEN)
                .issuedAt(LocalDateTime.now().minusMinutes(5)).expiresAt(LocalDateTime.now().plusMinutes(25))
                .status("SUBMITTED").build();
        event = SePayBankEvent.builder().id(9L).environment("SANDBOX").transferType("debit")
                .content(CODE).bankAccountXid("account-xid").accountNumber("12345")
                .transactionId("transaction-1").amount(BigDecimal.TEN).bankOccurredAt(LocalDateTime.now())
                .build();
        when(attempts.findByTransferCode(CODE)).thenReturn(Optional.of(attempt));
        when(donations.findById(6L)).thenReturn(Optional.of(donation));
        when(requests.findById(7L)).thenReturn(Optional.of(request));
        when(em.find(DonationSandboxRefund.class, 8L, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(attempt);
        Query query = mock(Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(eq("id"), eq(6L))).thenReturn(query);
    }

    @Test
    void accountMismatchCannotBindBankEventToDonation() {
        event.setBankAccountXid("other-account");
        assertThat(service.process(event).reason()).isEqualTo("REFUND_ACCOUNT_MISMATCH");
        assertThat(event.getDonationId()).isNull();
        event.setBankAccountXid("account-xid");
        event.setAccountNumber("other-number");
        assertThat(service.process(event).reason()).isEqualTo("REFUND_ACCOUNT_MISMATCH");
    }

    @Test
    void confirmedAttemptCannotBeSettledTwice() {
        attempt.setStatus("CONFIRMED");
        assertThat(service.process(event).reason()).isEqualTo("REFUND_ALREADY_COMPLETED");
        assertThat(event.getDonationId()).isEqualTo(6L);
    }

    @Test
    void financeReferenceAndSettledCampaignPreventDuplicateOutflow() {
        when(finance.expenseReferenceUsed(2L, "transaction-1")).thenReturn(true);
        assertThat(service.process(event).reason()).isEqualTo("REFUND_TRANSACTION_MISMATCH");
        when(finance.expenseReferenceUsed(2L, "transaction-1")).thenReturn(false);
        when(finance.settled(campaign)).thenReturn(true);
        assertThat(service.process(event).reason()).isEqualTo("REFUND_TRANSACTION_MISMATCH");
    }

    @Test
    void amountAndProviderIdMustMatchAttempt() {
        event.setAmount(BigDecimal.ONE);
        assertThat(service.process(event).reason()).isEqualTo("REFUND_TRANSACTION_MISMATCH");
        event.setAmount(BigDecimal.TEN);
        attempt.setProviderTransactionId("different-id");
        assertThat(service.process(event).reason()).isEqualTo("REFUND_TRANSACTION_MISMATCH");
    }

    @Test
    void bankTimestampMustStayInsideIssuedWindow() {
        event.setBankOccurredAt(attempt.getIssuedAt().minusNanos(1));
        assertThat(service.process(event).reason()).isEqualTo("REFUND_TIME_MISMATCH");
        event.setBankOccurredAt(attempt.getExpiresAt());
        assertThat(service.process(event).reason()).isEqualTo("REFUND_TIME_MISMATCH");
    }

    @Test
    void futureBankTimestampWaitsWithoutConsumingRefundReservation() {
        LocalDateTime future = BusinessTime.nowVietnam().plusMinutes(5);
        attempt.setIssuedAt(future.minusMinutes(10));
        attempt.setExpiresAt(future.plusMinutes(20));
        event.setBankOccurredAt(future);

        var result = service.process(event);

        assertThat(result.status()).isEqualTo("RECEIVED");
        assertThat(result.reason()).isEqualTo("REFUND_AWAITING_BANK_TIME");
        assertThat(attempt.getStatus()).isEqualTo("SUBMITTED");
    }
}
