package com.company.project.module.clan.dto.response;

public record SuccessionPlanResponse(Long id, long version, long revision, Long clanId, Long branchId,
        Long holderUserId, Long primaryUserId, Long backupUserId, boolean primaryAccepted,
        boolean backupAccepted, boolean revoked, int requiredConfirmations, int objectionDays) {}
