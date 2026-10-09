package com.company.project.module.familytree.dto.response;

import java.time.LocalDateTime;

public record GenealogyHistoryResponse(
        Long id,
        Long actorId,
        String actionType,
        String entityType,
        Long entityId,
        String oldValue,
        String newValue,
        LocalDateTime createdAt) {}
