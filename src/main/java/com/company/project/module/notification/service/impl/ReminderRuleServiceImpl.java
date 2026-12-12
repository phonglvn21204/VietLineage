package com.company.project.module.notification.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.module.event.entity.Event;
import com.company.project.module.notification.dto.request.EventAnnouncementRequest;
import com.company.project.module.notification.dto.response.EventAnnouncementResponse;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.audit.model.AuditEntry;
import java.time.Instant;
import java.util.Map;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.event.support.EventAuthorization;
import com.company.project.module.notification.dto.request.ReminderRuleRequest;
import com.company.project.module.notification.dto.response.ReminderRuleResponse;
import com.company.project.module.notification.entity.NotificationRule;
import com.company.project.module.notification.enums.NotificationChannel;
import com.company.project.module.notification.exception.NotificationException;
import com.company.project.module.notification.mapper.ReminderRuleMapper;
import com.company.project.module.notification.repository.NotificationRuleRepository;
import com.company.project.module.notification.service.ReminderRuleService;
import com.company.project.module.notification.service.ReminderWorker;
import com.company.project.module.notification.support.ReminderEventGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class ReminderRuleServiceImpl implements ReminderRuleService {
    private final EventAuthorization auth;
    private final AuditLogService audit;
    private final ReminderWorker worker;
    private final EventRepository events;
    private final ReminderEventGuard guard;
    private final NotificationRuleRepository rules;
    private final ReminderRuleMapper mapper;

    @Override
    public List<ReminderRuleResponse> list(Long callerId, Long clanId, Long eventId) {
        var caller = auth.caller(callerId);
        var clan = auth.clan(clanId);
        auth.requireRead(caller, clan);
        Event event = events.findVisibleById(clanId, eventId, auth.canManageEvents(caller, clan),
                auth.readableBranches(caller, clan), auth.managedBranches(caller, clan)).orElseThrow(EventAuthorization::notFound);
        if (!auth.canManageEvents(caller, clan) && (event.getBranch() == null
                || !auth.managedBranches(caller, clan).contains(event.getBranch().getId()))) {
            throw new AccessDeniedException("Event management permission required");
        }
        return rules.findByEventIdOrderById(eventId).stream().filter(r -> r.getDispatchAt() == null).map(mapper::toResponse).toList();
    }

    @Override
    @Transactional
    public ReminderRuleResponse create(Long callerId, Long clanId, Long eventId, ReminderRuleRequest request) {
        auth.caller(callerId);
        Event event = current(callerId, clanId, eventId, request.expectedEventVersion());
        NotificationRule rule = NotificationRule.builder().event(event).channel(NotificationChannel.IN_APP).build();
        apply(rule, request);
        return mapper.toResponse(rules.saveAndFlush(rule));
    }

    @Override
    @Transactional
    public ReminderRuleResponse update(Long callerId, Long clanId, Long eventId, Long ruleId, ReminderRuleRequest request) {
        auth.caller(callerId);
        current(callerId, clanId, eventId, request.expectedEventVersion());
        NotificationRule rule = rules.findByIdAndEventId(ruleId, eventId).orElseThrow(NotificationException::notFound);
        if (rule.getDispatchAt() != null) {
            throw NotificationException.invalidRequest();
        }
        if (request.expectedVersion() == null || rule.getVersion() != request.expectedVersion()) {
            throw NotificationException.versionConflict();
        }
        apply(rule, request);
        // Even a same-value replacement consumes its expected version.
        rule.setUpdatedAt(rule.getUpdatedAt().plusNanos(1000));
        rules.flush();
        return mapper.toResponse(rule);
    }

    @Override
    @Transactional
    public EventAnnouncementResponse announce(Long callerId, Long clanId, Long eventId, EventAnnouncementRequest request) {
        var caller = auth.caller(callerId);
        Event event = guard.lock(clanId, eventId);
        auth.requireWrite(caller, event);
        if (event.getBranch() == null) {
            throw NotificationException.invalidRequest();
        }
        var existing = rules.findByEventIdAndDispatchKey(eventId, request.idempotencyKey());
        if (existing.isPresent()) {
            if (existing.get().getDispatchEventVersion() != request.expectedEventVersion()) {
                throw NotificationException.versionConflict();
            }
            return announcement(existing.get());
        }
        if (event.getVersion() != request.expectedEventVersion()) {
            throw EventException.versionConflict();
        }
        if (event.getStatus() != EventStatus.PUBLISHED) {
            throw EventException.stateConflict();
        }
        NotificationRule rule = rules.saveAndFlush(NotificationRule.builder().event(event).channel(NotificationChannel.IN_APP)
                .name("Event announcement").enabled(true).triggerBeforeMinutes(0)
                .dispatchKey(request.idempotencyKey()).dispatchAt(Instant.now())
                .dispatchEventVersion(event.getVersion()).build());
        worker.queueAnnouncement(rule.getId(), rule.getDispatchAt());
        audit.append(new AuditEntry(callerId, "EVENT_ANNOUNCEMENT_QUEUE", "EVENT", eventId,
                Map.of("ruleId", rule.getId(), "version", event.getVersion())));
        return announcement(rule);
    }

    private EventAnnouncementResponse announcement(NotificationRule rule) {
        return new EventAnnouncementResponse(rule.getId(), rule.getEvent().getId(), rule.getDispatchKey(),
                rule.getDispatchEventVersion(), rule.getDispatchAt());
    }

    private Event current(Long callerId, Long clanId, Long eventId, long version) {
        EventAuthorization.requireId(eventId);
        Event event = guard.lock(clanId, eventId);
        auth.requireWrite(auth.caller(callerId), event);
        if (event.getVersion() != version) {
            throw EventException.versionConflict();
        }
        if (event.getStatus() == EventStatus.CANCELLED) {
            throw EventException.stateConflict();
        }
        return event;
    }

    private void apply(NotificationRule rule, ReminderRuleRequest request) {
        rule.setChannel(NotificationChannel.IN_APP);
        rule.setName(request.name());
        rule.setTriggerBeforeMinutes(request.triggerBeforeMinutes());
        rule.setEnabled(request.enabled());
    }
}
