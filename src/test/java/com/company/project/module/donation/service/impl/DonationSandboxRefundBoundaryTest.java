package com.company.project.module.donation.service.impl;

import com.company.project.module.donation.dto.request.SandboxRefundRequest;
import com.company.project.module.donation.entity.SePayBankEvent;
import com.company.project.module.donation.exception.DonationException;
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
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DonationSandboxRefundBoundaryTest {
    private static final String CODE = "RF1234567890123456";
    private final DonationSandboxRefundRepository attempts = mock(DonationSandboxRefundRepository.class);
    private final SePayBankHubProperties properties = mock(SePayBankHubProperties.class);
    private final DonationSandboxRefundServiceImpl service = new DonationSandboxRefundServiceImpl(
            mock(DonationAuthorization.class), mock(DonationFinancialAccess.class), attempts,
            mock(DonationRefundRequestRepository.class), mock(DonationPaymentIntentRepository.class),
            mock(DonationRepository.class), mock(DonationBankTransactionRepository.class),
            mock(DonationFinancialEntryRepository.class), mock(SePayBankAccountAccess.class),
            mock(SePayBankHubClient.class), properties, mock(DonationNoticeWriter.class),
            mock(EntityManager.class), mock(PlatformTransactionManager.class), mock(EventFinanceGate.class));

    @Test
    void onlySandboxDebitsWithOneExactRefundCodeReachAttemptLookup() {
        assertThat(service.process(event("LIVE", "debit", CODE))).isNull();
        assertThat(service.process(event("SANDBOX", "credit", CODE))).isNull();
        assertThat(service.process(event("SANDBOX", "debit", "ordinary transfer"))).isNull();
        verifyNoInteractions(attempts);

        assertThat(service.process(event("SANDBOX", "debit", CODE + " " + CODE)).reason())
                .isEqualTo("AMBIGUOUS_REFUND_CODE");
        assertThat(service.process(event("SANDBOX", "debit", "refund " + CODE)).reason())
                .isEqualTo("REFUND_CODE_MISMATCH");
        when(attempts.findByTransferCode(CODE)).thenReturn(Optional.empty());
        assertThat(service.process(event("SANDBOX", "debit", CODE))).isNull();
    }

    @Test
    void disabledOrLiveBankHubCannotInitiateSandboxRefund() {
        assertThatThrownBy(() -> service.initiate(1L, 2L, 3L, "key", mock(SandboxRefundRequest.class)))
                .isInstanceOf(DonationException.class);
        when(properties.isEnabled()).thenReturn(true);
        when(properties.getEnvironment()).thenReturn("LIVE");
        assertThatThrownBy(() -> service.initiate(1L, 2L, 3L, "key", mock(SandboxRefundRequest.class)))
                .isInstanceOf(DonationException.class);
        verifyNoInteractions(attempts);
    }

    private SePayBankEvent event(String environment, String type, String content) {
        return SePayBankEvent.builder().environment(environment).transferType(type).content(content).build();
    }
}
