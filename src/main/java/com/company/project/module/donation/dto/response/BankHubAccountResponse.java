package com.company.project.module.donation.dto.response;

import java.time.Instant;

public record BankHubAccountResponse(Long id, long version, Long fundAccountId, String bankCode,
        String maskedAccountNumber, String holderName, String state, boolean authorizedByCurrentOwner,
        Instant verifiedAt) {
}
