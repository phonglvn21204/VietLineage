package com.company.project.module.notification.support;

import com.company.project.module.event.entity.Event;
import com.company.project.module.event.mapper.EventMapper;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.event.support.EventAuthorization;
import com.company.project.module.event.support.EventReferenceGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReminderEventGuard {
    private final EventRepository events;
    private final EventReferenceGuard references;
    private final EventMapper mapper;

    public Event lock(Long clanId, Long eventId) {
        var trees = references.lockTrees(clanId, eventId, null);
        Event event = events.findOneByIdAndClanId(eventId, clanId).orElseThrow(EventAuthorization::notFound);
        references.requireCurrent(event, trees);
        references.resolve(clanId, mapper.toValues(event),
                event.getRelatedMember() == null ? null : event.getRelatedMember().getId(), false);
        return event;
    }
}
