package com.company.project.module.event.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.common.time.BusinessTime;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.dto.request.RecurrenceRequest;
import com.company.project.module.event.dto.response.RecurrenceResponse;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.entity.EventRecurrenceSeries;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.enums.RecurrencePattern;
import com.company.project.module.event.enums.RecurrenceSeriesStatus;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.repository.EventRecurrenceSeriesRepository;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.event.service.EventRecurrenceService;
import com.company.project.module.event.support.EventAuthorization;
import com.company.project.module.event.support.EventValidation;
import com.company.project.module.event.support.RecurrenceSchedule;
import com.company.project.module.event.support.calendar.VietnameseLunarCalendar;
import com.company.project.module.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class EventRecurrenceServiceImpl implements EventRecurrenceService {
    private final EventAuthorization auth;
    private final EventRecurrenceSeriesRepository series;
    private final EventRepository events;

    @Override
    public RecurrenceSchedule.Batch preview(Long callerId, Long clanId, RecurrenceRequest request) {
        authorize(callerId, clanId);
        return initial(request);
    }

    @Override
    @Transactional
    public RecurrenceResponse.Generation create(Long callerId, Long clanId, RecurrenceRequest request) {
        User caller = auth.caller(callerId);
        Clan clan = auth.clan(clanId);
        auth.requireWrite(caller, clan);
        var batch = initial(request);
        var input = request.event();
        var plan = request.schedule();
        var entity = EventRecurrenceSeries.builder().clan(clan).createdBy(caller)
                .name(input.name()).description(input.description()).eventType(input.type())
                .pattern(plan.pattern()).intervalCount(plan.interval()).startDate(plan.start())
                .startTimeOfDay(input.startTime().toLocalTime()).durationMinutes(request.durationMinutes())
                .endCondition(plan.end()).untilDate(plan.until()).maxOccurrences(plan.count())
                .leapPolicy(plan.leapPolicy()).day30Policy(plan.dayPolicy()).build();
        if (plan.pattern() == RecurrencePattern.YEARLY_LUNAR) {
            var lunar = VietnameseLunarCalendar.fromSolar(plan.start());
            entity.setLunarMonth(lunar.month());
            entity.setLunarDay(lunar.day());
            entity.setLunarLeapMonth(lunar.leapMonth());
        }
        series.saveAndFlush(entity);
        return persistBatch(entity, caller, batch);
    }

    @Override
    public PageResponse<RecurrenceResponse> list(Long callerId, Long clanId, int page, int size) {
        authorize(callerId, clanId);
        if (page < 0 || page > 100000 || size < 1 || size > 100) throw EventException.invalidRequest();
        var rows = series.findByClanIdOrderByIdDesc(clanId, PageRequest.of(page, size));
        return PageResponse.from(rows, rows.stream().map(RecurrenceResponse::from).toList());
    }

    @Override
    @Transactional
    public RecurrenceResponse.Generation generate(Long callerId, Long clanId, Long id, long version, LocalDate through) {
        User caller = authorize(callerId, clanId);
        var entity = locked(clanId, id, version);
        if (entity.getStatus() != RecurrenceSeriesStatus.ACTIVE) throw EventException.stateConflict();
        var schedule = new RecurrenceSchedule(entity.getStartDate(), entity.getPattern(), entity.getIntervalCount(),
                entity.getEndCondition(), entity.getUntilDate(), entity.getMaxOccurrences(),
                entity.getLeapPolicy(), entity.getDay30Policy());
        // Never silently recreate deleted occurrences or advance the cursor past an uncreated slot.
        return persistBatch(entity, caller, schedule.next(entity.getGeneratedCount(), through));
    }

    @Override
    @Transactional
    public RecurrenceResponse stop(Long callerId, Long clanId, Long id, long version) {
        User caller = authorize(callerId, clanId);
        var entity = locked(clanId, id, version);
        if (entity.getStatus() == RecurrenceSeriesStatus.STOPPED) return RecurrenceResponse.from(entity);
        entity.setStatus(RecurrenceSeriesStatus.STOPPED);
        entity.setStoppedAt(BusinessTime.nowUtc());
        entity.setStoppedBy(caller);
        return RecurrenceResponse.from(series.saveAndFlush(entity));
    }

    private User authorize(Long callerId, Long clanId) {
        User caller = auth.caller(callerId);
        auth.requireWrite(caller, auth.clan(clanId));
        return caller;
    }

    private EventRecurrenceSeries locked(Long clanId, Long id, long version) {
        EventAuthorization.requireId(id);
        EventValidation.version(version);
        var entity = series.lockScoped(id, clanId).orElseThrow(EventAuthorization::notFound);
        if (entity.getVersion() != version) throw EventException.versionConflict();
        return entity;
    }

    private RecurrenceSchedule.Batch initial(RecurrenceRequest request) {
        if (request == null || request.schedule().start().isBefore(BusinessTime.nowVietnam().toLocalDate())) {
            throw EventException.invalidRequest();
        }
        var batch = request.schedule().next(0, request.through());
        if (batch.slots().isEmpty()) throw EventException.invalidRequest();
        return batch;
    }

    private RecurrenceResponse.Generation persistBatch(EventRecurrenceSeries entity, User caller,
            RecurrenceSchedule.Batch batch) {
        List<Event> rows = new ArrayList<>();
        for (var slot : batch.slots()) {
            var start = slot.date().atTime(entity.getStartTimeOfDay());
            var end = entity.getDurationMinutes() == null ? null : start.plusMinutes(entity.getDurationMinutes());
            rows.add(Event.builder().clan(entity.getClan()).organizer(caller).name(entity.getName())
                    .description(entity.getDescription()).type(entity.getEventType())
                    .status(EventStatus.DRAFT).startTime(start).endTime(end)
                    .recurrenceSeries(entity).recurrenceIndex(slot.index())
                    .recurrenceOccurrenceKey("recurrence:" + entity.getId() + ":" + slot.index()).build());
        }
        // Atomic: generated count and all event rows commit together, under the series row lock.
        List<Long> ids = events.saveAllAndFlush(rows).stream().map(Event::getId).toList();
        if (!rows.isEmpty()) {
            entity.setGeneratedCount(entity.getGeneratedCount() + rows.size());
            series.saveAndFlush(entity);
        }
        return new RecurrenceResponse.Generation(RecurrenceResponse.from(entity), ids, batch.hasMore());
    }
}
