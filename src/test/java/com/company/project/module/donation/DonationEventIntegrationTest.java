package com.company.project.module.donation;

import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DonationEventIntegrationTest extends EventIntegrationFixture {
    @Test
    void eventDeletionWithCampaignIsConflictAndPreservesBothRows() throws Exception {
        Event event = event(EventStatus.DRAFT);
        long[] campaignId = new long[1];
        tx(() -> {
            DonationCampaign campaign = DonationCampaign.builder().clan(clan).event(event)
                    .name("Synthetic draft campaign").build();
            em.persist(campaign);
            campaignId[0] = campaign.getId();
        });
        error(owner, "DELETE", path(event) + "?expectedVersion=0", null, 409, "EVENT_IN_USE");
        assertThat(events.findById(event.getId()).orElseThrow().getVersion()).isZero();
        tx(() -> assertThat(em.find(DonationCampaign.class, campaignId[0]).getEvent().getId())
                .isEqualTo(event.getId()));
    }
}
