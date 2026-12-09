package com.company.project.module.clan.dto.request;

public record SuccessionCommand(long expectedVersion, Long branchId, Long primaryUserId, Long backupUserId,
        Long candidateUserId, Long planId, String choice, boolean accept, String triggerType, String description,
        String decision, boolean evidenceVerified, boolean backupVerified, String reason) {}
