package com.company.project.module.donation.model;

import com.company.project.module.donation.dto.request.CampaignRequest;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.exception.DonationException;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CampaignValues(String name, String purpose, String cancellationRules, String supportContact,
        BigDecimal targetAmount, LocalDateTime opensAt, LocalDateTime closesAt) {
    public CampaignValues {
        if (name == null || closesAt != null && (opensAt == null || !closesAt.isAfter(opensAt))) {
            throw DonationException.invalidRequest();
        }
    }

    public static CampaignValues create(CampaignRequest r) {
        return new CampaignValues(r.name(), r.purpose(), r.cancellationRules(), r.supportContact(),
                r.targetAmount(), r.opensAt(), r.closesAt());
    }

    public static CampaignValues merge(DonationCampaign c, CampaignRequest r) {
        return new CampaignValues(r.provided().contains("name") ? r.name() : c.getName(),
                r.provided().contains("purpose") ? r.purpose() : c.getPurpose(),
                r.provided().contains("cancellationRules") ? r.cancellationRules() : c.getCancellationRules(),
                r.provided().contains("supportContact") ? r.supportContact() : c.getSupportContact(),
                r.provided().contains("targetAmount") ? r.targetAmount() : c.getTargetAmount(),
                r.provided().contains("opensAt") ? r.opensAt() : c.getOpensAt(),
                r.provided().contains("closesAt") ? r.closesAt() : c.getClosesAt());
    }

    public void requireOpen() {
        if (purpose == null || cancellationRules == null || supportContact == null || opensAt == null) {
            throw DonationException.invalidRequest();
        }
        new DonationWindow(opensAt, closesAt);
    }
}
