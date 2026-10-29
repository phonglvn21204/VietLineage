package com.company.project.module.clan.dto.response;

import java.time.LocalDateTime;

/** Single list row for platform-admin clan listing; per-row aggregates stay scalar. */
public record AdminClanSummaryResponse(Long id, String code, String name, Long ownerId,
        long activeMembers, LocalDateTime createdAt) {
}
