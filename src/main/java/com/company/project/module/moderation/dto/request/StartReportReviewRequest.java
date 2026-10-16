package com.company.project.module.moderation.dto.request;

import com.company.project.module.moderation.support.ReportInput;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Set;

public record StartReportReviewRequest(long expectedVersion, long expectedTargetVersion) {
    public static StartReportReviewRequest parse(String raw) {
        JsonNode node = ReportInput.parse(raw, Set.of("expectedVersion", "expectedTargetVersion"));
        return new StartReportReviewRequest(ReportInput.number(node, "expectedVersion", 0),
                ReportInput.number(node, "expectedTargetVersion", 0));
    }
}
