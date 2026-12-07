package com.company.project.module.donation.validator;

import com.company.project.module.donation.dto.request.SandboxPaymentRequest;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.support.DonationJsonInput;
import com.fasterxml.jackson.databind.JsonNode;

public final class SandboxPaymentValidator {
    private SandboxPaymentValidator() {}

    public static SandboxPaymentRequest read(JsonNode body) {
        String account = DonationJsonInput.text(body, "senderAccountNumber", 32, false);
        if (account != null && !account.matches("[0-9]{6,32}")) {
            throw DonationException.invalidRequest();
        }
        return new SandboxPaymentRequest(DonationJsonInput.version(body, "expectedVersion"), account);
    }
}
