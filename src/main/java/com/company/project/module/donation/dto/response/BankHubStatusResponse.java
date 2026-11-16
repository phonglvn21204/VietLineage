package com.company.project.module.donation.dto.response;

import java.time.Instant;

public record BankHubStatusResponse(boolean enabled, String environment, long version, String state,
        boolean authorizationRequired, Instant pendingUntil) {
}
