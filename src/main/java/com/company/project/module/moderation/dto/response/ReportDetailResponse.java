package com.company.project.module.moderation.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReportDetailResponse(@JsonUnwrapped ReportReceiptResponse receipt,
        ReportSubmittedContent submittedContent, Review review) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Review(Long reviewerId, Instant startedAt, Long submittedTargetVersion,
            Long reviewedTargetVersion, long currentTargetVersion, String note) {
    }
}
