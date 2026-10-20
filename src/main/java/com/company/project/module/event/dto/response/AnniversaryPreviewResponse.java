package com.company.project.module.event.dto.response;

import java.time.LocalDate;
import java.util.List;

public record AnniversaryPreviewResponse(
        Long memberId, int year, long treeVersion, long memberVersion,
        String status, String reason, List<Occurrence> occurrences) {
    public record Occurrence(LocalDate solarDate, boolean leapMonth, boolean dayAdjusted) {
    }
}
