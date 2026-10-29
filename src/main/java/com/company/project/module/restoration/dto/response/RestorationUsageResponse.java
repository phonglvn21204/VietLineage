package com.company.project.module.restoration.dto.response;
import java.time.Instant;
public record RestorationUsageResponse(Long periodId, int limit, long consumed, long reserved, long remaining,
        Instant startsAt, Instant endsAt) {
}
