package com.company.project.module.donation.validator;

import com.company.project.module.donation.dto.request.SandboxRefundRequest;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.support.DonationJsonInput;
import com.company.project.module.donation.support.DonationValidation;
import com.fasterxml.jackson.databind.JsonNode;

public final class SandboxRefundValidator {
    private SandboxRefundValidator() {}

    public static SandboxRefundRequest read(JsonNode body) {
        JsonNode amount = body.path("amount");
        if (!amount.isIntegralNumber()) {
            throw DonationException.invalidRequest();
        }
        return new SandboxRefundRequest(
                DonationJsonInput.version(body, "expectedVersion"),
                DonationJsonInput.version(body, "expectedRequestVersion"),
                DonationValidation.amount(amount.decimalValue()));
    }
}
