package com.company.project.module.donation.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record DonationInstructionsResponse(Long snapshotId, String bankSource, String accountNumber,
        String holderName, String verificationBasis, String paymentCode, String transferContent,
        BigDecimal amount, String qrUrl, LocalDateTime expiresAt) {
    public DonationInstructionsResponse(Long snapshotId, String bankSource, String accountNumber,
            String holderName, String verificationBasis) {
        this(snapshotId, bankSource, accountNumber, holderName, verificationBasis, null, null, null, null, null);
    }
}
