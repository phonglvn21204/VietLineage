package com.company.project.module.donation.support;

import com.company.project.module.donation.entity.DonationCampaign;

public interface DonationPaymentEligibility {
    boolean enabled();

    EligibleAccount requireEligible(DonationCampaign campaign);

    record EligibleAccount(String environment, String bankAccountXid, String bankCode,
            String accountNumber, String holderName) {
    }
}
