package com.company.project.module.donation.dto.request;

import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.support.DonationJsonInput;
import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

public record CampaignRequest(Set<String> provided, String name, String purpose,
        String cancellationRules, String supportContact, Long eventId, Long fundAccountId,
        Long expectedFundAccountVersion, BigDecimal targetAmount, LocalDateTime opensAt,
        LocalDateTime closesAt, long expectedVersion) {
    public CampaignRequest {
        provided = Set.copyOf(provided);
    }

    public static CampaignRequest fromJson(JsonNode body, boolean patch) {
        if (patch && body.size() < 2) {
            throw DonationException.invalidRequest();
        }
        Set<String> provided = new HashSet<>();
        body.fieldNames().forEachRemaining(provided::add);
        Long fundId = DonationJsonInput.id(body, "fundAccountId");
        Long fundVersion = null;
        if (fundId != null) {
            fundVersion = DonationJsonInput.version(body, "expectedFundAccountVersion");
        } else if (body.has("expectedFundAccountVersion")) {
            throw DonationException.invalidRequest();
        }
        BigDecimal target = null;
        if (body.hasNonNull("targetAmount")) {
            if (!body.get("targetAmount").isIntegralNumber() || body.get("targetAmount").bigIntegerValue().signum() <= 0) {
                throw DonationException.invalidRequest();
            }
            target = new BigDecimal(body.get("targetAmount").bigIntegerValue());
        }
        if (body.has("currency") && (!body.get("currency").isTextual()
                || !"VND".equals(body.get("currency").textValue()))) {
            throw DonationException.invalidRequest();
        }
        return new CampaignRequest(provided,
                DonationJsonInput.text(body, "name", 255, !patch || body.has("name")),
                DonationJsonInput.text(body, "purpose", 2000, false),
                DonationJsonInput.text(body, "cancellationRules", 2000, false),
                DonationJsonInput.text(body, "supportContact", 500, false),
                DonationJsonInput.id(body, "eventId"), fundId, fundVersion, target,
                DonationJsonInput.date(body, "opensAt"), DonationJsonInput.date(body, "closesAt"),
                patch ? DonationJsonInput.version(body, "expectedVersion") : 0);
    }
}
