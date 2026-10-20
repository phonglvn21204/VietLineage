package com.company.project.module.moderation.dto.response;

import com.company.project.module.moderation.enums.ReportHistoryEvent;
import com.company.project.module.moderation.enums.ReportOutcome;
import com.company.project.module.moderation.enums.ReportStatus;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReportHistoryResponse(Long id, ReportHistoryEvent eventType, long reportVersion, Long actorId,
        Instant occurredAt, ReportStatus fromStatus, ReportStatus toStatus, Long observedTargetVersion,
        ReportOutcome outcomeCode, Long reviewedTargetVersion, Long currentTargetVersion, String actionKind, Long actionId) {
}
