package com.company.project.module.moderation.dto.response;

public record ReportSubmissionResponse(boolean created, ReportReceiptResponse receipt) {
}
