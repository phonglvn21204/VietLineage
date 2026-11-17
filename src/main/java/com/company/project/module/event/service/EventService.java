package com.company.project.module.event.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.event.dto.request.CreateEventRequest;
import com.company.project.module.event.dto.request.EventListRequest;
import com.company.project.module.event.dto.request.EventVersionRequest;
import com.company.project.module.event.dto.request.UpdateEventRequest;
import com.company.project.module.event.dto.response.EventResponse;
import com.company.project.module.event.dto.response.EventSummaryResponse;
import com.company.project.module.event.dto.response.EventResponsibleResponse;
import org.springframework.data.domain.Pageable;

public interface EventService {
    PageResponse<EventResponsibleResponse> responsibleCandidates(Long callerId, Long clanId, Pageable page);

    EventResponse create(Long callerId, Long clanId, CreateEventRequest request);

    PageResponse<EventSummaryResponse> list(Long callerId, Long clanId, EventListRequest request);

    EventResponse detail(Long callerId, Long clanId, Long eventId);

    EventResponse update(Long callerId, Long clanId, Long eventId, UpdateEventRequest request);

    EventResponse publish(Long callerId, Long clanId, Long eventId, EventVersionRequest request);

    EventResponse cancel(Long callerId, Long clanId, Long eventId, EventVersionRequest request);

    void delete(Long callerId, Long clanId, Long eventId, long expectedVersion);
}
