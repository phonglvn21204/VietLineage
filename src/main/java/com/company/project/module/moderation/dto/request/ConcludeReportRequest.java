package com.company.project.module.moderation.dto.request;

import com.company.project.module.moderation.enums.ReportOutcome;
import com.company.project.module.moderation.enums.ReportStatus;
import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.support.ReportInput;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Set;

public record ConcludeReportRequest(long expectedVersion, long expectedTargetVersion, ReportStatus decision,
        ReportOutcome outcomeCode, String note, ActionReference actionReference) {
    public record ActionReference(String type, long id) {
    }

    public static ConcludeReportRequest parse(String raw) {
        JsonNode node = ReportInput.parse(raw, Set.of("expectedVersion", "expectedTargetVersion", "decision", "outcomeCode", "note", "actionReference"));
        ReportStatus decision;
        ReportOutcome outcome;
        try {
            decision = ReportStatus.valueOf(ReportInput.text(node, "decision", 1, 32));
            outcome = ReportOutcome.valueOf(ReportInput.text(node, "outcomeCode", 1, 32));
        } catch (IllegalArgumentException error) {
            throw ReportException.invalid();
        }
        ActionReference action = null;
        if (decision == ReportStatus.RESOLVED && outcome == ReportOutcome.ACTION_VERIFIED) {
            JsonNode ref = node.get("actionReference");
            ReportInput.object(ref, Set.of("type", "id"));
            String type = ReportInput.text(ref, "type", 1, 64);
            if (!type.matches("[A-Z_]+")) {
                throw ReportException.unsupportedAction();
            }
            action = new ActionReference(type, ReportInput.number(ref, "id", 1));
        } else if (decision != ReportStatus.REJECTED || outcome == ReportOutcome.ACTION_VERIFIED || node.has("actionReference")) {
            throw ReportException.invalid();
        }
        return new ConcludeReportRequest(ReportInput.number(node, "expectedVersion", 0),
                ReportInput.number(node, "expectedTargetVersion", 0), decision, outcome,
                ReportInput.text(node, "note", 10, 2000), action);
    }
}
