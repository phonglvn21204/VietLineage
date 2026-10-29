package com.company.project.module.clan.dto.response;

import java.time.LocalDateTime;
import java.util.Map;

public record AdminClanResponse(Long id, String code, String name, String description, Long ownerId,
        LocalDateTime createdAt, Map<String, Long> memberCounts, long treeCount) {
}
