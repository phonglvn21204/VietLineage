package com.company.project.module.donation.support;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.entity.FundAccount;
import com.company.project.module.donation.entity.FundAccountVersion;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.repository.DonationCampaignRepository;
import com.company.project.module.event.entity.Event;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DonationDispositionLocksBoundaryTest {
    private final EntityManager em = mock(EntityManager.class);
    private final Query query = mock(Query.class);
    private final DonationConfigurationLocks locks = mock(DonationConfigurationLocks.class);
    private final DonationCampaignRepository campaigns = mock(DonationCampaignRepository.class);
    private final DonationDispositionLocks disposition = new DonationDispositionLocks(em, locks, campaigns);

    @BeforeEach
    void setup() {
        when(em.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(List.<Object[]>of(new Object[]{10L, 11L}));
    }

    @Test
    void donationMustBelongToCallerBeforeReadingCampaigns() {
        when(query.getResultList()).thenReturn(List.of());
        assertThatThrownBy(() -> disposition.lock(1L, 20L, 3L)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(campaigns, locks);
    }

    @Test
    void missingAndIdenticalTargetsCannotBeMoved() {
        assertThatThrownBy(() -> disposition.lock(1L, null, 3L)).isInstanceOf(DonationException.class);
        assertThatThrownBy(() -> disposition.lock(1L, 11L, 3L)).isInstanceOf(DonationException.class);
        when(query.getResultList()).thenReturn(List.<Object[]>of(new Object[]{10L, null}));
        assertThatThrownBy(() -> disposition.lock(1L, 20L, 3L)).isInstanceOf(DonationException.class);
        verifyNoInteractions(campaigns, locks);
    }

    @Test
    void bothCampaignReferencesMustExistInsideDonationClan() {
        assertThatThrownBy(() -> disposition.lock(1L, 20L, 3L)).isInstanceOf(DonationException.class);
        when(campaigns.referenceIds(20L, 10L)).thenReturn(List.<Object[]>of(new Object[]{null, null}));
        assertThatThrownBy(() -> disposition.lock(1L, 20L, 3L)).isInstanceOf(DonationException.class);
        when(campaigns.referenceIds(11L, 10L)).thenReturn(List.<Object[]>of(new Object[]{null, null}));
        validCampaigns();
        assertThat(disposition.lock(1L, 20L, 3L)).isNotNull();
    }

    @Test
    void changedTargetReferenceIsRejectedAfterLocks() {
        validCampaigns();
        var changed = DonationCampaign.builder().id(20L).event(Event.builder().id(99L).build()).build();
        when(campaigns.findById(20L)).thenReturn(Optional.of(changed));
        assertThatThrownBy(() -> disposition.lock(1L, 20L, 3L)).isInstanceOf(DonationException.class);
        verify(locks).lockEvents(10L, null, null);
    }

    @Test
    void eventFundsAndCampaignsAreLockedInStableOrder() {
        validCampaigns();
        when(campaigns.referenceIds(20L, 10L)).thenReturn(List.<Object[]>of(new Object[]{7L, 30L}));
        when(campaigns.referenceIds(11L, 10L)).thenReturn(List.<Object[]>of(new Object[]{null, 29L}));
        FundAccountVersion version = mock(FundAccountVersion.class);
        FundAccount account = mock(FundAccount.class);
        when(version.getFundAccount()).thenReturn(account);
        when(account.getId()).thenReturn(30L);
        when(campaigns.findById(20L)).thenReturn(Optional.of(DonationCampaign.builder().id(20L)
                .event(Event.builder().id(7L).build()).fundAccountVersion(version).build()));

        assertThat(disposition.lock(1L, 20L, 3L).target().getId()).isEqualTo(20L);
        var order = inOrder(locks, campaigns);
        order.verify(locks).lockEvents(10L, null, 7L);
        order.verify(locks).account(10L, 29L);
        order.verify(locks).account(10L, 30L);
        order.verify(campaigns).lockId(11L, 10L);
        order.verify(campaigns).lockId(20L, 10L);
    }

    private void validCampaigns() {
        when(campaigns.referenceIds(20L, 10L)).thenReturn(List.<Object[]>of(new Object[]{null, null}));
        when(campaigns.referenceIds(11L, 10L)).thenReturn(List.<Object[]>of(new Object[]{null, null}));
        when(campaigns.lockId(11L, 10L)).thenReturn(Optional.of(11L));
        when(campaigns.lockId(20L, 10L)).thenReturn(Optional.of(20L));
        when(campaigns.findById(11L)).thenReturn(Optional.of(DonationCampaign.builder().id(11L).build()));
        when(campaigns.findById(20L)).thenReturn(Optional.of(DonationCampaign.builder().id(20L).build()));
    }
}
