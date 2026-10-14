package com.company.project.module.donation.dto.response;

import com.company.project.module.donation.enums.DonationProofPurpose;
import java.time.LocalDateTime;

public record DonationProofResponse(Long id, DonationProofPurpose purpose, Long refundRequestId,
        String mime, long sizeBytes, LocalDateTime recordedAt) {
}
