package com.company.project.module.subscription.dto.response;

import java.time.Instant;

public record AdminRevisionResponse<T>(Long id, long version, Long actorId, Instant recordedAt,
        String reasonCode, String note, Long sourceRevisionId, T terms) {
}
