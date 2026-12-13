package com.company.project.module.donation.service.impl;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.SePayBankEvent;
import com.company.project.module.donation.enums.DonationRecordOrigin;
import com.company.project.module.donation.enums.ProviderReceiptResult;
import com.company.project.module.donation.repository.DonationBankTransactionRepository;
import com.company.project.module.donation.repository.DonationCampaignRepository;
import com.company.project.module.donation.repository.DonationFinancialEntryRepository;
import com.company.project.module.donation.repository.DonationPaymentIntentRepository;
import com.company.project.module.donation.repository.DonationRepository;
import com.company.project.module.donation.repository.SePayBankEventRepository;
import com.company.project.module.donation.support.DonationNoticeWriter;
import com.company.project.module.eventfinance.support.EventFinanceGate;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DonationProviderReceiptGuardTest {
    @Test
    void unknownInboxEventCannotReachFinancialRows() {
        Fixture f = fixture();
        assertThat(f.confirm(null)).isEqualTo(ProviderReceiptResult.DUPLICATE_TRANSACTION);
        assertThat(f.confirm(0L)).isEqualTo(ProviderReceiptResult.DUPLICATE_TRANSACTION);
        assertThat(f.confirm(12L)).isEqualTo(ProviderReceiptResult.DUPLICATE_TRANSACTION);
    }

    @Test
    void absentDonationOrCampaignScopeCannotConfirmReceipt() {
        Fixture f = fixture();
        f.inboxReady();
        assertThat(f.confirm(12L)).isEqualTo(ProviderReceiptResult.DONATION_NOT_FOUND);
        f.scope(List.<Object[]>of(new Object[]{1L, null}));
        assertThat(f.confirm(12L)).isEqualTo(ProviderReceiptResult.DONATION_NOT_FOUND);
        f.scope(List.<Object[]>of(new Object[]{1L, 2L}));
        assertThat(f.confirm(12L)).isEqualTo(ProviderReceiptResult.DONATION_NOT_FOUND);
        when(f.em.find(Clan.class, 1L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(mock(Clan.class));
        assertThat(f.confirm(12L)).isEqualTo(ProviderReceiptResult.DONATION_NOT_FOUND);
        when(f.campaigns.lockId(2L, 1L)).thenReturn(Optional.of(2L));
        assertThat(f.confirm(12L)).isEqualTo(ProviderReceiptResult.DONATION_NOT_FOUND);
    }

    @Test
    void lockedDonationStillNeedsMatchingRecordedOriginAndIntent() {
        Fixture f = fixture();
        f.inboxReady();
        f.scope(List.<Object[]>of(new Object[]{1L, 2L}));
        when(f.em.find(Clan.class, 1L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(mock(Clan.class));
        when(f.campaigns.lockId(2L, 1L)).thenReturn(Optional.of(2L));
        when(f.lock.getResultList()).thenReturn(List.of(11L));
        Donation donation = mock(Donation.class);
        when(f.donations.findById(11L)).thenReturn(Optional.of(donation));
        assertThat(f.confirm(12L)).isEqualTo(ProviderReceiptResult.DONATION_NOT_FOUND);
        when(f.intents.findByDonationId(11L)).thenReturn(Optional.of(mock(com.company.project.module.donation.entity.DonationPaymentIntent.class)));
        when(donation.getRecordOrigin()).thenReturn(DonationRecordOrigin.LEGACY_UNRECONCILED);
        assertThat(f.confirm(12L)).isEqualTo(ProviderReceiptResult.DONATION_NOT_FOUND);
    }

    @SuppressWarnings("unchecked")
    private Fixture fixture() {
        DonationRepository donations = mock(DonationRepository.class);
        DonationPaymentIntentRepository intents = mock(DonationPaymentIntentRepository.class);
        DonationCampaignRepository campaigns = mock(DonationCampaignRepository.class);
        SePayBankEventRepository bankEvents = mock(SePayBankEventRepository.class);
        EntityManager em = mock(EntityManager.class);
        TypedQuery<Object[]> scope = mock(TypedQuery.class);
        Query lock = mock(Query.class);
        when(em.createQuery(anyString(), eq(Object[].class))).thenReturn(scope);
        when(scope.setParameter(eq("id"), eq(11L))).thenReturn(scope);
        when(scope.getResultList()).thenReturn(List.of());
        when(em.createNativeQuery(anyString())).thenReturn(lock);
        when(lock.setParameter(eq("id"), eq(11L))).thenReturn(lock);
        when(lock.getResultList()).thenReturn(List.of());
        var service = new DonationProviderReceiptServiceImpl(donations, intents, campaigns,
                mock(DonationBankTransactionRepository.class), mock(DonationFinancialEntryRepository.class),
                bankEvents, mock(DonationNoticeWriter.class), em, mock(EventFinanceGate.class));
        return new Fixture(donations, intents, campaigns, bankEvents, em, scope, lock, service);
    }

    private record Fixture(DonationRepository donations, DonationPaymentIntentRepository intents,
            DonationCampaignRepository campaigns, SePayBankEventRepository bankEvents, EntityManager em,
            TypedQuery<Object[]> scope, Query lock, DonationProviderReceiptServiceImpl service) {
        private void inboxReady() {
            when(bankEvents.lockId(12L)).thenReturn(Optional.of(12L));
            when(bankEvents.findById(12L)).thenReturn(Optional.of(mock(SePayBankEvent.class)));
        }
        private void scope(List<Object[]> value) {
            when(scope.getResultList()).thenReturn(value);
        }
        private ProviderReceiptResult confirm(Long eventId) {
            return service.confirm(11L, eventId, "SANDBOX", "account", "transaction",
                    BigDecimal.TEN, LocalDateTime.of(2026, 1, 1, 0, 0));
        }
    }
}
