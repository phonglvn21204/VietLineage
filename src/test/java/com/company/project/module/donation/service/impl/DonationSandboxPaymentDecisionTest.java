package com.company.project.module.donation.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.module.donation.dto.request.SandboxPaymentRequest;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationPaymentIntent;
import com.company.project.module.donation.entity.FundAccount;
import com.company.project.module.donation.entity.FundAccountIdentity;
import com.company.project.module.donation.entity.FundAccountVersion;
import com.company.project.module.donation.mapper.SandboxPaymentMapper;
import com.company.project.module.donation.repository.DonationPaymentIntentRepository;
import com.company.project.module.donation.repository.DonationRepository;
import com.company.project.module.donation.repository.DonationSandboxPaymentRepository;
import com.company.project.module.donation.service.DonationFinancialService;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.donation.support.DonationFinancialAccess;
import com.company.project.module.donation.support.SePayBankAccountAccess;
import com.company.project.module.donation.support.SePayBankHubClient;
import com.company.project.module.donation.support.SePayBankHubProperties;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DonationSandboxPaymentDecisionTest {
    private final DonationAuthorization auth = mock(DonationAuthorization.class);
    private final DonationFinancialAccess access = mock(DonationFinancialAccess.class);
    private final DonationPaymentIntentRepository intents = mock(DonationPaymentIntentRepository.class);
    private final DonationSandboxPaymentRepository attempts = mock(DonationSandboxPaymentRepository.class);
    private final SePayBankHubProperties properties = mock(SePayBankHubProperties.class);
    private final DonationSandboxPaymentServiceImpl service = new DonationSandboxPaymentServiceImpl(
            mock(DonationFinancialService.class), auth, access, mock(DonationRepository.class), intents, attempts,
            mock(SePayBankAccountAccess.class), mock(SePayBankHubClient.class), properties,
            mock(SandboxPaymentMapper.class), mock(EntityManager.class), mock(PlatformTransactionManager.class));
    private final User donor = User.builder().id(3L).build();

    @BeforeEach
    void setup() {
        when(auth.caller(3L)).thenReturn(donor);
        when(access.visible(2L, donor)).thenReturn(Donation.builder().id(2L).donor(donor).build());
    }

    @Test
    void disabledSandboxCannotInitiateProviderPayment() {
        assertThatThrownBy(() -> service.initiate(3L, 2L, "key", mock(SandboxPaymentRequest.class)))
                .isInstanceOf(com.company.project.module.donation.exception.DonationException.class);
        when(properties.isEnabled()).thenReturn(true);
        when(properties.getEnvironment()).thenReturn("LIVE");
        assertThatThrownBy(() -> service.initiate(3L, 2L, "key", mock(SandboxPaymentRequest.class)))
                .isInstanceOf(com.company.project.module.donation.exception.DonationException.class);
        verifyNoInteractions(attempts);
    }

    @Test
    void paymentStateIsDisabledWhenSandboxOrIntentIsUnavailable() {
        assertThat(service.state(3L, 2L).enabled()).isFalse();
        when(properties.isEnabled()).thenReturn(true);
        when(properties.getEnvironment()).thenReturn("SANDBOX");
        assertThat(service.state(3L, 2L).enabled()).isFalse();
        when(intents.findByDonationId(2L)).thenReturn(Optional.of(
                DonationPaymentIntent.builder().environment("LIVE").build()));
        assertThat(service.state(3L, 2L).enabled()).isFalse();
    }

    @Test
    void anotherUserCannotInspectDonorsSandboxAttempt() {
        when(access.visible(2L, donor)).thenReturn(Donation.builder().id(2L)
                .donor(User.builder().id(9L).build()).build());
        assertThatThrownBy(() -> service.state(3L, 2L)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(intents, attempts);
    }

    @Test
    void paymentStateRequiresSandboxIntentBoundToCurrentReceiverAccount() {
        FundAccountIdentity identity = FundAccountIdentity.builder().accountNumber("12345").build();
        FundAccount account = FundAccount.builder().identity(identity).build();
        FundAccountVersion version = FundAccountVersion.builder().fundAccount(account).build();
        when(access.visible(2L, donor)).thenReturn(Donation.builder().id(2L).donor(donor)
                .fundAccountVersion(version).build());
        when(properties.isEnabled()).thenReturn(true);
        when(properties.getEnvironment()).thenReturn("SANDBOX");
        when(intents.findByDonationId(2L)).thenReturn(Optional.of(
                DonationPaymentIntent.builder().environment("SANDBOX").accountNumber("12345").build()));
        assertThat(service.state(3L, 2L).enabled()).isTrue();

        when(intents.findByDonationId(2L)).thenReturn(Optional.of(
                DonationPaymentIntent.builder().environment("SANDBOX").accountNumber("other").build()));
        assertThat(service.state(3L, 2L).enabled()).isFalse();
    }
}
