package com.company.project.module.event.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.dto.request.CreateEventRequest;
import com.company.project.module.event.dto.request.EventListRequest;
import com.company.project.module.event.dto.request.EventVersionRequest;
import com.company.project.module.event.dto.request.UpdateEventRequest;
import com.company.project.module.event.dto.response.EventResponse;
import com.company.project.module.event.dto.response.EventSummaryResponse;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.mapper.EventMapper;
import com.company.project.module.event.model.EventReferences;
import com.company.project.module.event.model.EventValues;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.event.service.EventService;
import com.company.project.module.event.support.EventAuthorization;
import com.company.project.module.event.support.EventCandidateFactory;
import com.company.project.module.event.support.EventConstraintViolation;
import com.company.project.module.event.support.EventReferenceGuard;
import com.company.project.module.event.support.EventValidation;
import com.company.project.module.user.entity.User;
import com.company.project.module.eventfinance.repository.EventFinancePlanRepository;
import com.company.project.module.eventfinance.support.EventCollectionWindow;
import com.company.project.module.event.dto.response.EventResponsibleResponse;
import com.company.project.module.event.repository.EventResponsibleRepository;
import com.company.project.module.event.support.EventResponsibility;
import com.company.project.module.user.enums.UserStatus;
import org.springframework.data.domain.Pageable;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class EventServiceImpl implements EventService {
    private final EventAuthorization auth;
    private final EventReferenceGuard references;
    private final EventRepository events;
    private final EventMapper mapper;
    private final EventFinancePlanRepository financePlans;
    private final EventResponsibleRepository responsibleAccounts;
    private final EventResponsibility responsibility;

    @Override
    public PageResponse<EventResponsibleResponse> responsibleCandidates(Long callerId, Long clanId, Pageable page) {
        User caller = auth.caller(callerId);
        Clan clan = auth.clan(clanId);
        auth.requireWrite(caller, clan);
        var accounts = responsibleAccounts.candidates(clanId, clan.getOwner().getId(), UserStatus.ACTIVE, page);
        return PageResponse.from(accounts, accounts.stream()
                .map(user -> new EventResponsibleResponse(user.getId(), user.getFullName())).toList());
    }

    @Override
    @Transactional
    public EventResponse create(Long callerId, Long clanId, CreateEventRequest request) {
        User caller = auth.caller(callerId);
        Clan clan = auth.clan(clanId);
        auth.requireWrite(caller, clan);
        EventValues values = EventCandidateFactory.create(request);
        references.lockTrees(clanId, null, values.relatedMemberId());
        EventReferences resolved = references.resolve(clanId, values, null, false);
        Event event = Event.builder().clan(clan).organizer(caller).build();
        User responsible = responsibility.resolve(clan, values.responsibleUserId(), null);
        apply(event, values, resolved, responsible);
        return mapper.toResponse(events.saveAndFlush(event));
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<EventSummaryResponse> list(Long callerId, Long clanId, EventListRequest request) {
        User caller = auth.caller(callerId);
        Clan clan = auth.clan(clanId);
        auth.requireRead(caller, clan);
        if (request == null) {
            throw EventException.invalidRequest();
        }
        var page = events.findVisible(clanId, auth.canManageEvents(caller, clan), request);
        return PageResponse.from(page, page.getContent().stream().map(mapper::toSummary).toList());
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public EventResponse detail(Long callerId, Long clanId, Long eventId) {
        User caller = auth.caller(callerId);
        Clan clan = auth.clan(clanId);
        auth.requireRead(caller, clan);
        EventAuthorization.requireId(eventId);
        return mapper.toResponse(events.findVisibleById(clanId, eventId, auth.canManageEvents(caller, clan))
                .orElseThrow(EventAuthorization::notFound));
    }

    @Override
    @Transactional
    public EventResponse update(Long callerId, Long clanId, Long eventId, UpdateEventRequest request) {
        requireWrite(callerId, clanId);
        if (request == null) {
            throw EventException.invalidRequest();
        }
        Event event = mutation(clanId, eventId, request.expectedVersion(),
                request.relatedMemberIdProvided() ? request.relatedMemberId() : null);
        if (event.getStatus() == EventStatus.CANCELLED) {
            throw EventException.stateConflict();
        }
        EventValues values = EventCandidateFactory.merge(mapper.toValues(event), request, event.getStatus());
        if (!Objects.equals(event.getEndTime(), values.endTime())) {
            financePlans.findByEventIdAndClanId(eventId, clanId).ifPresent(plan -> {
                LocalDateTime now = EventCollectionWindow.now();
                LocalDateTime newCutoff = EventCollectionWindow.earlier(values.endTime(), plan.getCollectionClosesAt());
                if ("FUNDRAISING".equals(plan.getState())
                        && EventCollectionWindow.due(EventCollectionWindow.cutoff(plan), now)
                        && !EventCollectionWindow.due(newCutoff, now)) {
                    throw EventException.stateConflict();
                }
            });
        }
        EventReferences resolved = references.resolve(clanId, values,
                event.getRelatedMember() == null ? null : event.getRelatedMember().getId(),
                event.getStatus() == EventStatus.PUBLISHED);
        User responsible = responsibility.resolve(event.getClan(), values.responsibleUserId(),
                event.getResponsibleUser() == null ? null : event.getResponsibleUser().getId());
        apply(event, values, resolved, responsible);
        touch(event);
        events.flush();
        return mapper.toResponse(event);
    }

    @Override
    @Transactional
    public EventResponse publish(Long callerId, Long clanId, Long eventId, EventVersionRequest request) {
        requireWrite(callerId, clanId);
        Event event = mutation(clanId, eventId, version(request), null);
        requireStatus(event, EventStatus.DRAFT);
        EventValues values = EventCandidateFactory.validate(mapper.toValues(event), EventStatus.PUBLISHED);
        references.resolve(clanId, values,
                event.getRelatedMember() == null ? null : event.getRelatedMember().getId(), true);
        event.setStatus(EventStatus.PUBLISHED);
        events.flush();
        return mapper.toResponse(event);
    }

    @Override
    @Transactional
    public EventResponse cancel(Long callerId, Long clanId, Long eventId, EventVersionRequest request) {
        requireWrite(callerId, clanId);
        Event event = mutation(clanId, eventId, version(request), null);
        requireStatus(event, EventStatus.PUBLISHED);
        event.setStatus(EventStatus.CANCELLED);
        events.flush();
        return mapper.toResponse(event);
    }

    @Override
    @Transactional
    public void delete(Long callerId, Long clanId, Long eventId, long expectedVersion) {
        requireWrite(callerId, clanId);
        Event event = mutation(clanId, eventId, expectedVersion, null);
        requireStatus(event, EventStatus.DRAFT);
        if (events.countDonations(eventId) != 0 || events.countNotificationRules(eventId) != 0
                || events.countMedia(eventId) != 0 || financePlans.existsByEventId(eventId)) {
            throw EventException.inUse();
        }
        try {
            if (events.deleteDraftRow(eventId, clanId, expectedVersion) != 1) {
                throw EventException.versionConflict();
            }
            events.flush();
        } catch (DataIntegrityViolationException ex) {
            if (EventConstraintViolation.deleteDependency(ex)) {
                throw EventException.inUse();
            }
            throw ex;
        }
    }

    private void requireWrite(Long callerId, Long clanId) {
        User caller = auth.caller(callerId);
        Clan clan = auth.clan(clanId);
        auth.requireWrite(caller, clan);
    }

    private Event mutation(Long clanId, Long eventId, long expectedVersion, Long candidateMemberId) {
        EventAuthorization.requireId(eventId);
        EventValidation.version(expectedVersion);
        if (!events.existsByIdAndClanId(eventId, clanId)) {
            throw EventAuthorization.notFound();
        }
        Set<Long> lockedTrees = references.lockTrees(clanId, eventId, candidateMemberId);
        Event event = events.findOneByIdAndClanId(eventId, clanId).orElseThrow(EventAuthorization::notFound);
        references.requireCurrent(event, lockedTrees);
        if (event.getVersion() != expectedVersion) {
            throw EventException.versionConflict();
        }
        return event;
    }

    private long version(EventVersionRequest request) {
        if (request == null) {
            throw EventException.invalidRequest();
        }
        return request.expectedVersion();
    }

    private void requireStatus(Event event, EventStatus required) {
        if (event.getStatus() != required) {
            throw EventException.stateConflict();
        }
    }

    private void apply(Event event, EventValues values, EventReferences refs, User responsible) {
        event.setName(values.name());
        event.setDescription(values.description());
        event.setType(values.type());
        event.setStartTime(values.startTime());
        event.setEndTime(values.endTime());
        event.setRelatedMember(refs.member());
        event.setLocation(refs.location());
        event.setResponsibleUser(responsible);
    }

    private void touch(Event event) {
        // Even a valid PATCH that repeats values consumes a version, invalidating older commands.
        LocalDateTime now = LocalDateTime.now();
        event.setUpdatedAt(now.equals(event.getUpdatedAt()) ? now.plusNanos(1000) : now);
    }
}
