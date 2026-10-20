package com.company.project.module.donation.dto.request;

import com.company.project.module.donation.support.DonationJsonInput;
import com.fasterxml.jackson.databind.JsonNode;

public record CampaignCommandRequest(long expectedVersion, String reason) {
    public static CampaignCommandRequest fromJson(JsonNode body, boolean cancel) {
        return new CampaignCommandRequest(DonationJsonInput.version(body, "expectedVersion"),
                cancel ? DonationJsonInput.text(body, "reason", 2000, true) : null);
    }
}
