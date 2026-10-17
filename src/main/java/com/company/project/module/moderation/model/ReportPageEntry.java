package com.company.project.module.moderation.model;

import com.company.project.module.moderation.enums.ReportOutcome;
import com.company.project.module.moderation.enums.ReportStatus;

import java.time.Instant;

/** Immutable receipt metadata selected with the page filter; authorization is checked again separately. */
public record ReportPageEntry(Long id, long version, ReportStatus status, Instant submittedAt,
        Instant changedAt, ReportOutcome outcomeCode) {
}
