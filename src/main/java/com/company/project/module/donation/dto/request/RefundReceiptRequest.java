package com.company.project.module.donation.dto.request;

import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.model.RefundReceiptState;
import com.company.project.module.donation.support.DonationJsonInput;
import com.fasterxml.jackson.databind.JsonNode;

public record RefundReceiptRequest(long expectedVersion, RefundReceiptState state, String reason, Long proofId) {
    public static RefundReceiptRequest fromJson(JsonNode body) {
        var state = RefundReceiptState.command(DonationJsonInput.text(body, "state", 32, true));
        if (state == RefundReceiptState.AWAITING_CONFIRMATION) {
            throw DonationException.invalidRequest();
        }
        Long proofId = DonationJsonInput.id(body, "proofId");
        if (proofId != null && state != RefundReceiptState.NOT_RECEIVED) {
            throw DonationException.invalidRequest();
        }
        return new RefundReceiptRequest(DonationJsonInput.version(body, "expectedVersion"), state,
                DonationJsonInput.text(body, "reason", 2000, state != RefundReceiptState.RECEIVED), proofId);
    }
}
