package com.company.project.module.moderation.dto.response;

import com.company.project.module.moderation.enums.ReportOutcome;
import com.company.project.module.moderation.enums.ReportReviewAvailability;
import com.company.project.module.moderation.enums.ReportStatus;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReportReceiptResponse(Long id, long version, ReportStatus status, Instant submittedAt,
        Instant updatedAt, ReportReviewAvailability reviewAvailability, ReportOutcome outcomeCode) {
}
