package com.company.project.module.donation.support;

import com.company.project.module.donation.enums.DonationCampaignStatus;
import com.company.project.module.donation.exception.DonationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DonationCampaignLifecycleTest {
    @ParameterizedTest
    @CsvSource({"DRAFT,OPEN,true", "DRAFT,CANCELLED,true", "OPEN,CLOSED,true", "OPEN,CANCELLED,true",
            "CLOSED,CANCELLED,true", "DRAFT,DRAFT,false", "DRAFT,CLOSED,false", "OPEN,DRAFT,false",
            "OPEN,OPEN,false", "CLOSED,DRAFT,false", "CLOSED,OPEN,false", "CLOSED,CLOSED,false",
            "CANCELLED,DRAFT,false", "CANCELLED,OPEN,false", "CANCELLED,CLOSED,false", "CANCELLED,CANCELLED,false"})
    void checksEveryPairWithoutReopeningOrAssumingCommandIdempotency(
            DonationCampaignStatus current, DonationCampaignStatus target, boolean allowed) {
        if (allowed) {
            assertThat(DonationCampaignLifecycle.transition(current, target)).isEqualTo(target);
        } else {
            var error = assertThrows(DonationException.class,
                    () -> DonationCampaignLifecycle.transition(current, target));
            assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(error.getErrorCode()).isEqualTo("DONATION_STATE_CONFLICT");
        }
    }

    @Test
    void missingStateDoesNotDefaultLegacyDataToOpen() {
        var error = assertThrows(DonationException.class,
                () -> DonationCampaignLifecycle.transition(null, DonationCampaignStatus.OPEN));
        assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThrows(DonationException.class,
                () -> DonationCampaignLifecycle.transition(DonationCampaignStatus.DRAFT, null));
    }
}
