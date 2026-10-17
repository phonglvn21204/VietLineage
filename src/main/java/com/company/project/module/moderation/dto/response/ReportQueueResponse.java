package com.company.project.module.moderation.dto.response;

import com.company.project.module.moderation.dto.request.ReportTargetRequest;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReportQueueResponse(@JsonUnwrapped ReportReceiptResponse receipt, boolean contentAvailable,
        ReportTargetRequest target, String reasonCode) {
}
