package com.company.project.module.donation.validator;

import com.company.project.module.donation.exception.DonationException;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Locale;

public final class RefundDestinationValidator {
    private RefundDestinationValidator() {}

    public static String text(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || !value.isTextual()) {
            throw DonationException.invalidRequest();
        }
        String result = value.textValue();
        if (!result.equals(result.strip())
                || result.codePoints().anyMatch(Character::isISOControl)) {
            throw DonationException.invalidRequest();
        }
        return result;
    }

    public static void validate(JsonNode body) {
        boolean any =
                body.has("destinationBankCode")
                        || body.has("destinationAccountNumber")
                        || body.has("destinationHolderName");
        if (!any) {
            return; // Older manual requests remain readable/replayable.
        }
        String bank = text(body, "destinationBankCode");
        if (!bank.matches("[A-Z0-9]{2,20}")
                || !bank.equals(bank.toUpperCase(Locale.ROOT))
                || !text(body, "destinationAccountNumber").matches("[A-Za-z0-9]{3,64}")) {
            throw DonationException.invalidRequest();
        }
        String holder = text(body, "destinationHolderName");
        if (holder.isBlank() || holder.length() < 3 || holder.length() > 120) {
            throw DonationException.invalidRequest();
        }
    }
}
