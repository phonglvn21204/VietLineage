package com.company.project.module.donation.mapper;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.entity.FundAccount;
import com.company.project.module.donation.entity.FundAccountIdentity;
import com.company.project.module.donation.entity.FundAccountVersion;
import com.company.project.module.event.entity.Event;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DonationConfigurationMapperBoundaryTest {
    private final DonationConfigurationMapper mapper = new DonationConfigurationMapperImpl();

    @Test
    void campaignViewKeepsOptionalAssociationsAbsentAndStopAcknowledgementRedacted() {
        assertThat(mapper.campaign(null)).isNull();
        DonationCampaign campaign = mock(DonationCampaign.class);
        when(campaign.getId()).thenReturn(10L);
        when(campaign.getName()).thenReturn("Community fund");
        var withoutLinks = mapper.campaign(campaign);
        assertThat(withoutLinks.clanId()).isNull();
        assertThat(withoutLinks.eventId()).isNull();
        assertThat(withoutLinks.fundAccountVersionId()).isNull();
        Clan clan = mock(Clan.class);
        Event event = mock(Event.class);
        FundAccountVersion snapshot = mock(FundAccountVersion.class);
        when(clan.getId()).thenReturn(1L);
        when(event.getId()).thenReturn(2L);
        when(snapshot.getId()).thenReturn(3L);
        when(snapshot.getConfigVersion()).thenReturn(4L);
        when(campaign.getClan()).thenReturn(clan);
        when(campaign.getEvent()).thenReturn(event);
        when(campaign.getFundAccountVersion()).thenReturn(snapshot);
        var linked = mapper.campaign(campaign);
        assertThat(linked.clanId()).isEqualTo(1L);
        assertThat(linked.eventId()).isEqualTo(2L);
        assertThat(linked.fundAccountVersionId()).isEqualTo(3L);
        assertThat(linked.fundAccountVersion()).isEqualTo(4L);
        var stopped = mapper.stopped(campaign);
        assertThat(stopped.name()).isNull();
        assertThat(stopped.eventId()).isNull();
        assertThat(stopped.clanId()).isEqualTo(1L);
    }

    @Test
    void accountViewPreservesSnapshotIdentityAndVerificationBasis() {
        assertThat(mapper.account(null, null)).isNull();
        FundAccount account = mock(FundAccount.class);
        FundAccountVersion snapshot = mock(FundAccountVersion.class);
        when(account.getId()).thenReturn(5L);
        when(snapshot.getId()).thenReturn(6L);
        when(snapshot.getHolderName()).thenReturn("Owner Declared");
        var partial = mapper.account(account, snapshot);
        assertThat(partial.bankSource()).isNull();
        assertThat(partial.holderName()).isEqualTo("Owner Declared");
        assertThat(partial.verificationBasis()).isEqualTo("OWNER_DECLARED_NOT_BANK_VERIFIED");
        Clan clan = mock(Clan.class);
        FundAccountIdentity identity = mock(FundAccountIdentity.class);
        when(clan.getId()).thenReturn(1L);
        when(identity.getBankSource()).thenReturn("BANK");
        when(identity.getAccountNumber()).thenReturn("12345");
        when(account.getClan()).thenReturn(clan);
        when(account.getIdentity()).thenReturn(identity);
        var linked = mapper.account(account, snapshot);
        assertThat(linked.clanId()).isEqualTo(1L);
        assertThat(linked.bankSource()).isEqualTo("BANK");
        assertThat(linked.accountNumber()).isEqualTo("12345");
        assertThat(mapper.account(null, snapshot).snapshotId()).isEqualTo(6L);
        assertThat(mapper.account(account, null).holderName()).isNull();
    }
}
