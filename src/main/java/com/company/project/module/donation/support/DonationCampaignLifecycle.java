package com.company.project.module.donation.support;

import com.company.project.module.donation.enums.DonationCampaignStatus;
import com.company.project.module.donation.exception.DonationException;

public final class DonationCampaignLifecycle {
    private DonationCampaignLifecycle() {
    }

    public static DonationCampaignStatus transition(
            DonationCampaignStatus current, DonationCampaignStatus target) {
        if (current == null || target == null) {
            throw DonationException.invalidRequest();
        }
        boolean allowed = switch (current) {
            case DRAFT -> target == DonationCampaignStatus.OPEN || target == DonationCampaignStatus.CANCELLED;
            case OPEN -> target == DonationCampaignStatus.CLOSED || target == DonationCampaignStatus.CANCELLED;
            case CLOSED -> target == DonationCampaignStatus.CANCELLED;
            case CANCELLED -> false;
        };
        if (!allowed) {
            throw DonationException.stateConflict();
        }
        return target;
    }
}
