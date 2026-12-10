package com.company.project.module.event.dto.response;

import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.familytree.enums.GenealogyCalendar;

import java.time.LocalDate;

public record AnniversaryDirectoryResponse(
        Long memberId, Long treeId, String fullName, String avatarUrl,
        GenealogyCalendar calendar, int originalMonth, int originalDay, Boolean originalLeapMonth,
        int occurrenceYear, LocalDate solarDate, boolean leapMonth, boolean dayAdjusted,
        String creationStatus, Long eventId, EventStatus eventStatus) {
}
