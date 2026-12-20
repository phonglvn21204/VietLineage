package com.company.project.module.clan.dto.response;

import java.time.Instant;

public record InactivitySuccessionResponse(Long clanId, long version, Long ownerId, Long candidateId, boolean canManage,
        Integer inactiveDays, Integer graceDays, String status, Instant lastActivityAt,
        Instant warningAt, Instant transferAfter, Instant acceptedAt) { }
