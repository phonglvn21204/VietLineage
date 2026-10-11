package com.company.project.module.event.repository;

import com.company.project.module.event.dto.request.EventListRequest;
import com.company.project.module.event.entity.Event;
import org.springframework.data.domain.Page;

import java.util.Optional;

public interface EventReadRepository {
    Page<Event> findVisible(Long clanId, boolean owner, EventListRequest request);

    Optional<Event> findVisibleById(Long clanId, Long eventId, boolean owner);
}
