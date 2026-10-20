package com.company.project.module.donation.dto.request;

import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.support.DonationJsonInput;
import com.fasterxml.jackson.databind.JsonNode;

public record FundAccountRequest(String bankSource, String accountNumber, String holderName,
        Boolean enabled, long expectedVersion) {
    public static FundAccountRequest fromJson(JsonNode body, boolean patch) {
        if (patch && body.size() < 2) {
            throw DonationException.invalidRequest();
        }
        Boolean enabled = null;
        if (body.has("enabled")) {
            if (!body.get("enabled").isBoolean()) {
                throw DonationException.invalidRequest();
            }
            enabled = body.get("enabled").booleanValue();
        }
        String holder = DonationJsonInput.text(body, "holderName", 255, !patch || body.has("holderName"));
        String bank = patch ? null : exactIdentity(body, "bankSource");
        String number = patch ? null : exactIdentity(body, "accountNumber");
        return new FundAccountRequest(bank, number, holder, enabled,
                patch ? DonationJsonInput.version(body, "expectedVersion") : 0);
    }

    private static String exactIdentity(JsonNode body, String key) {
        String value = DonationJsonInput.text(body, key, 64, true);
        // Identity is opaque and exact, not guessed bank-specific normalization.
        if (!value.equals(body.get(key).textValue())) {
            throw DonationException.invalidRequest();
        }
        return value;
    }
}
