package com.company.project.module.website.dto.response;

import java.time.Instant;

public record AccessCodeResponse(Long id, long version, boolean trustedIssuance, boolean isActive,
        Integer maxUses, Integer usedCount, Instant issuedAt, Instant expiresAt) {
}
