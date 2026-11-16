package com.company.project.module.donation.dto.request;

import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.support.DonationJsonInput;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;

public record BankHubLinkRequest(long expectedVersion, String purpose, Long accountId) {
    public static BankHubLinkRequest fromJson(JsonNode body) {
        String purpose = DonationJsonInput.text(body, "purpose", 32, true);
        Long account = DonationJsonInput.id(body, "accountId");
        if (!Set.of("LINK_BANK_ACCOUNT", "UNLINK_BANK_ACCOUNT", "REACTIVATE_BANK_ACCOUNT").contains(purpose)
                || "LINK_BANK_ACCOUNT".equals(purpose) && account != null
                || !"LINK_BANK_ACCOUNT".equals(purpose) && account == null) {
            throw DonationException.invalidRequest();
        }
        return new BankHubLinkRequest(DonationJsonInput.version(body, "expectedVersion"), purpose, account);
    }
}
