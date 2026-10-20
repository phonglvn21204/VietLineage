package com.company.project.module.donation.dto.response;

public record DonationInstructionsResponse(Long snapshotId, String bankSource, String accountNumber,
        String holderName, String verificationBasis) {
}
