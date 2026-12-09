package com.company.project.module.clan.dto.response;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

public record SuccessionRequestResponse(Long id, long version, long revision, Long clanId, Long branchId,
        Long holderUserId, Long candidateUserId, Long requesterUserId, Long planId, boolean backupCandidate,
        String status, String triggerType, String description, boolean candidateAccepted, int validConfirmations,
        int requiredConfirmations, int objectionDays, Instant windowEndsAt, Instant completedAt,
        boolean authorityCurrent, List<Evidence> evidence, List<Statement> statements) {
    public record Evidence(Long id, Long uploaderUserId, String contentType, long sizeBytes, String state) {}
    public record Statement(Long id, long revision, Long actorUserId, String kind, String reason, LocalDateTime recordedAt) {}
}
