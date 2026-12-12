package com.company.project.module.event.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.common.exception.AccessDeniedException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.repository.FamilyBranchRepository;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.familytree.support.BranchAccess;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.audit.model.AuditEntry;
import java.util.Map;
import java.util.List;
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
    private final BranchAccess branchAccess;
    private final FamilyBranchRepository branches;
    private final FamilyTreeRepository trees;
    private final AuditLogService audit;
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
        Clan clan = auth.lockClan(clanId);
        FamilyBranch branch = null;
        if (request.branchId() != null) {
            branch = branches.findById(request.branchId()).orElseThrow(EventAuthorization::notFound);
            if (!clanId.equals(branch.getTree().getClan().getId()) || !branchAccess.active(branch)) {
                throw EventException.invalidReference();
            }
            trees.findOneById(branch.getTree().getId()).orElseThrow(EventAuthorization::notFound);
        }
        Event event = Event.builder().clan(clan).organizer(caller).branch(branch).build();
        auth.requireWrite(caller, event);
        EventValues values = EventCandidateFactory.create(request);
        references.lockTrees(clanId, null, values.relatedMemberId());
        EventReferences resolved = references.resolve(clanId, values, null, branch != null);
        User responsible = responsibility.resolve(clan, values.responsibleUserId(), null);
        requireBranchReferences(event, resolved, responsible);
        apply(event, values, resolved, responsible);
        events.saveAndFlush(event);
        auditBranch(event, callerId, "BRANCH_EVENT_CREATE");
        return mapper.toResponse(event);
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
        var page = events.findVisible(clanId, auth.canManageEvents(caller, clan), request,
                auth.readableBranches(caller, clan), auth.managedBranches(caller, clan));
        return PageResponse.from(page, page.getContent().stream().map(mapper::toSummary).toList());
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public EventResponse detail(Long callerId, Long clanId, Long eventId) {
        User caller = auth.caller(callerId);
        Clan clan = auth.clan(clanId);
        auth.requireRead(caller, clan);
        EventAuthorization.requireId(eventId);
        return mapper.toResponse(events.findVisibleById(clanId, eventId, auth.canManageEvents(caller, clan),
                auth.readableBranches(caller, clan), auth.managedBranches(caller, clan))
                .orElseThrow(EventAuthorization::notFound));
    }

    @Override
    @Transactional
    public EventResponse update(Long callerId, Long clanId, Long eventId, UpdateEventRequest request) {
        auth.caller(callerId);
        if (request == null) {
            throw EventException.invalidRequest();
        }
        Event event = mutation(callerId, clanId, eventId, request.expectedVersion(),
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
                event.getBranch() != null || event.getStatus() == EventStatus.PUBLISHED);
        User responsible = responsibility.resolve(event.getClan(), values.responsibleUserId(),
                event.getResponsibleUser() == null ? null : event.getResponsibleUser().getId());
        requireBranchReferences(event, resolved, responsible);
        apply(event, values, resolved, responsible);
        touch(event);
        events.flush();
        auditBranch(event, callerId, "BRANCH_EVENT_UPDATE");
        return mapper.toResponse(event);
    }

    @Override
    @Transactional
    public EventResponse publish(Long callerId, Long clanId, Long eventId, EventVersionRequest request) {
        auth.caller(callerId);
        Event event = mutation(callerId, clanId, eventId, version(request), null);
        requireStatus(event, EventStatus.DRAFT);
        EventValues values = EventCandidateFactory.validate(mapper.toValues(event), EventStatus.PUBLISHED);
        EventReferences resolved = references.resolve(clanId, values,
                event.getRelatedMember() == null ? null : event.getRelatedMember().getId(), true);
        requireBranchReferences(event, resolved, event.getResponsibleUser());
        event.setStatus(EventStatus.PUBLISHED);
        events.flush();
        auditBranch(event, callerId, "BRANCH_EVENT_PUBLISH");
        return mapper.toResponse(event);
    }

    @Override
    @Transactional
    public EventResponse cancel(Long callerId, Long clanId, Long eventId, EventVersionRequest request) {
        auth.caller(callerId);
        Event event = mutation(callerId, clanId, eventId, version(request), null);
        requireStatus(event, EventStatus.PUBLISHED);
        event.setStatus(EventStatus.CANCELLED);
        events.flush();
        auditBranch(event, callerId, "BRANCH_EVENT_CANCEL");
        return mapper.toResponse(event);
    }

    @Override
    @Transactional
    public void delete(Long callerId, Long clanId, Long eventId, long expectedVersion) {
        auth.caller(callerId);
        Event event = mutation(callerId, clanId, eventId, expectedVersion, null);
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
            auditBranch(event, callerId, "BRANCH_EVENT_DELETE");
        } catch (DataIntegrityViolationException ex) {
            if (EventConstraintViolation.deleteDependency(ex)) {
                throw EventException.inUse();
            }
            throw ex;
        }
    }

    private Event mutation(Long callerId, Long clanId, Long eventId, long expectedVersion, Long candidateMemberId) {
        var user = auth.caller(callerId);
        Clan clan = auth.lockClan(clanId);
        if (!auth.canManageEvents(user, clan) && auth.managedBranches(user, clan).equals(List.of(0L))) {
            throw new AccessDeniedException("Event management permission required");
        }
        EventAuthorization.requireId(eventId);
        EventValidation.version(expectedVersion);
        if (!events.existsByIdAndClanId(eventId, clanId)) {
            throw EventAuthorization.notFound();
        }
        Set<Long> lockedTrees = references.lockTrees(clanId, eventId, candidateMemberId);
        Event event = events.findOneByIdAndClanId(eventId, clanId).orElseThrow(EventAuthorization::notFound);
        references.requireCurrent(event, lockedTrees);
        auth.requireWrite(auth.caller(callerId), event);
        if (event.getVersion() != expectedVersion) {
            throw EventException.versionConflict();
        }
        return event;
    }

    private void requireBranchReferences(Event event, EventReferences refs, User responsible) {
        FamilyBranch branch = event.getBranch();
        if (branch == null) {
            return;
        }
        if (refs.member() != null) {
            branchAccess.requireMember(branch, refs.member());
        }
        if (responsible != null && (branch.getHeadUser() == null || !responsible.getId().equals(branch.getHeadUser().getId()))
                && !branchAccess.audienceBranches(responsible.getId()).contains(branch.getId())) {
            throw EventException.invalidReference();
        }
    }

    private void auditBranch(Event event, Long callerId, String action) {
        if (event.getBranch() != null) {
            audit.append(new AuditEntry(callerId, action, "EVENT", event.getId(),
                    Map.of("branchId", event.getBranch().getId(), "version", event.getVersion(), "status", event.getStatus().name())));
        }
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
