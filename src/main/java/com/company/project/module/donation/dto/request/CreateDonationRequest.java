package com.company.project.module.donation.dto.request;

import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.support.DonationValidation;
import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.Set;

public record CreateDonationRequest(
        BigDecimal amount,
        String currency,
        String message,
        long expectedCampaignVersion,
        long expectedFundAccountVersion) {
    private static final Set<String> ALLOWED = Set.of(
            "amount", "currency", "message", "expectedCampaignVersion", "expectedFundAccountVersion");

    public CreateDonationRequest {
        amount = DonationValidation.amount(amount);
        currency = DonationValidation.currency(currency);
        message = DonationValidation.message(message);
        expectedCampaignVersion = DonationValidation.version(expectedCampaignVersion);
        expectedFundAccountVersion = DonationValidation.version(expectedFundAccountVersion);
    }

    public static CreateDonationRequest fromJson(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw DonationException.invalidRequest();
        }
        body.fieldNames().forEachRemaining(field -> {
            if (!ALLOWED.contains(field)) {
                throw DonationException.invalidRequest();
            }
        });
        JsonNode amount = body.get("amount");
        if (amount == null || !amount.isIntegralNumber()) {
            throw DonationException.invalidRequest();
        }
        return new CreateDonationRequest(
                amount.decimalValue(), text(body, "currency", true), text(body, "message", false),
                version(body, "expectedCampaignVersion"), version(body, "expectedFundAccountVersion"));
    }

    private static String text(JsonNode body, String field, boolean required) {
        JsonNode value = body.get(field);
        if (!required && (value == null || value.isNull())) {
            return null;
        }
        if (value == null || !value.isTextual()) {
            throw DonationException.invalidRequest();
        }
        return value.textValue();
    }

    private static long version(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || !value.isIntegralNumber() || !value.canConvertToLong()) {
            throw DonationException.invalidRequest();
        }
        return DonationValidation.version(value.longValue());
    }
}
