package com.company.project.module.donation.dto.request;

import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.support.DonationJsonInput;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.Set;

public record BankHubEventRequest(String eventXid, String eventType, String bankAccountXid,
        String linkTokenXid, long occurredAt) {
    public static BankHubEventRequest fromJson(JsonNode body) {
        if (!"1.0".equals(DonationJsonInput.text(body, "version", 16, true))) {
            throw DonationException.invalidRequest();
        }
        String type = DonationJsonInput.text(body, "event", 64, true);
        if (!Set.of("BANK_ACCOUNT_LINKED", "BANK_ACCOUNT_REACTIVATED", "BANK_ACCOUNT_UNLINKED",
                "BANK_ACCOUNT_INACTIVATED").contains(type)) {
            throw DonationException.invalidRequest();
        }
        long time = DonationJsonInput.version(body, "timestamp");
        if (time == 0 || time > Instant.now().getEpochSecond() + 300) {
            throw DonationException.invalidRequest();
        }
        JsonNode metadata = body.get("metadata");
        if (metadata == null || !metadata.isObject()) {
            throw DonationException.invalidRequest();
        }
        return new BankHubEventRequest(DonationJsonInput.text(body, "xid", 128, true), type,
                DonationJsonInput.text(metadata, "bank_account_xid", 128, true),
                DonationJsonInput.text(metadata, "link_token_xid", 128, false), time);
    }

    public boolean activates() {
        return "BANK_ACCOUNT_LINKED".equals(eventType) || "BANK_ACCOUNT_REACTIVATED".equals(eventType);
    }
}
