package com.company.project.module.event.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.event.dto.request.RecurrenceRequest;
import com.company.project.module.event.dto.response.RecurrenceResponse;
import com.company.project.module.event.support.RecurrenceSchedule;
import java.time.LocalDate;

public interface EventRecurrenceService {
    RecurrenceSchedule.Batch preview(Long callerId, Long clanId, RecurrenceRequest request);
    RecurrenceResponse.Generation create(Long callerId, Long clanId, RecurrenceRequest request);
    PageResponse<RecurrenceResponse> list(Long callerId, Long clanId, int page, int size);
    RecurrenceResponse.Generation generate(Long callerId, Long clanId, Long id, long version, LocalDate through);
    RecurrenceResponse.FutureEdit editFuture(Long callerId, Long clanId, Long id, long version,
            String name, String description, java.time.LocalTime time, Integer durationMinutes);
    RecurrenceResponse stop(Long callerId, Long clanId, Long id, long version);
}
