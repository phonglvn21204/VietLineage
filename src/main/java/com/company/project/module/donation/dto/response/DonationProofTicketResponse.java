package com.company.project.module.donation.dto.response;

import java.time.Instant;
import java.util.Map;

public record DonationProofTicketResponse(Long ticketId, String url, String httpMethod,
        Instant expiresAt, Map<String, String> requiredHeaders) {
}
