package com.company.project.module.moderation.mapper;

import com.company.project.module.moderation.dto.response.ReportHistoryResponse;
import com.company.project.module.moderation.dto.response.ReportReceiptResponse;
import com.company.project.module.moderation.dto.response.ReportSubmittedContent;
import com.company.project.module.moderation.entity.Report;
import com.company.project.module.moderation.entity.ReportHistory;
import com.company.project.module.moderation.enums.ReportReviewAvailability;
import com.company.project.module.moderation.model.ReportTargetSnapshot;
import com.company.project.module.moderation.model.ReportPageEntry;
import org.springframework.stereotype.Component;

@Component
public class ReportMapper {
    public ReportReceiptResponse receipt(Report report, ReportReviewAvailability availability) {
        return new ReportReceiptResponse(report.getId(), report.getVersion(), report.getStatus(), report.getSubmittedAt(),
                report.getChangedAt(), availability, report.getOutcomeCode());
    }

    public ReportReceiptResponse receipt(ReportPageEntry entry, ReportReviewAvailability availability) {
        return new ReportReceiptResponse(entry.id(), entry.version(), entry.status(), entry.submittedAt(),
                entry.changedAt(), availability, entry.outcomeCode());
    }

    public ReportSubmittedContent submitted(Report report, ReportTargetSnapshot target) {
        return new ReportSubmittedContent(target.selector(), report.getReason(), report.getDescription(), report.getConcernsOwner());
    }

    public ReportHistoryResponse history(ReportHistory history) {
        return new ReportHistoryResponse(history.getId(), history.getEventType(), history.getReportVersion(), history.getActor().getId(),
                history.getOccurredAt(), history.getFromStatus(), history.getToStatus(), history.getObservedTargetVersion(),
                history.getOutcomeCode(), history.getReviewedTargetVersion(), history.getCurrentTargetVersion(),
                history.getActionKind(), history.getActionId());
    }
}
