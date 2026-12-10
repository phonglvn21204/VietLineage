package com.company.project.module.event.dto.response;

import com.company.project.module.event.entity.EventRecurrenceSeries;
import com.company.project.module.event.enums.RecurrencePattern;
import com.company.project.module.event.enums.RecurrenceEndCondition;
import com.company.project.module.event.enums.RecurrenceSeriesStatus;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public record RecurrenceResponse(Long id, Long clanId, long version, String name, String description, Integer durationMinutes,
        RecurrencePattern pattern, int interval, LocalDate startDate, LocalTime startTime,
        RecurrenceEndCondition endCondition, LocalDate untilDate, Integer maxOccurrences,
        RecurrenceSeriesStatus status, int generatedCount) {
    public static RecurrenceResponse from(EventRecurrenceSeries s) {
        return new RecurrenceResponse(s.getId(), s.getClan().getId(), s.getVersion(), s.getName(), s.getDescription(), s.getDurationMinutes(),
                s.getPattern(), s.getIntervalCount(), s.getStartDate(), s.getStartTimeOfDay(),
                s.getEndCondition(), s.getUntilDate(), s.getMaxOccurrences(), s.getStatus(), s.getGeneratedCount());
    }

    public record FutureEdit(RecurrenceResponse series, int updatedDrafts, int preservedOccurrences) {}

    public record Generation(RecurrenceResponse series, List<Long> eventIds, boolean hasMore) {}
}
