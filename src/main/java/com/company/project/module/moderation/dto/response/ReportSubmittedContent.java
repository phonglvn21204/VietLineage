package com.company.project.module.moderation.dto.response;

import com.company.project.module.moderation.dto.request.ReportTargetRequest;

public record ReportSubmittedContent(ReportTargetRequest target, String reasonCode, String description, boolean concernsOwner) {
}
