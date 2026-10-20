package com.company.project.module.donation.dto.response;

import java.time.LocalDateTime;

public record FundAccountResponse(Long id, Long clanId, long version, boolean enabled,
        Long snapshotId, String bankSource, String accountNumber, String holderName,
        String verificationBasis, LocalDateTime createdAt) {
}
