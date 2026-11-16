package com.company.project.module.donation.dto.response;

import java.time.Instant;

public record BankHubLinkResponse(long connectionVersion, String purpose, String hostedLinkUrl,
        Instant expiresAt) {
}
