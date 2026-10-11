package com.company.project.module.notification.service.impl;

import com.company.project.module.event.entity.Event;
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
    private final EventRepository events;
    private final ReminderEventGuard guard;
    private final NotificationRuleRepository rules;
    private final ReminderRuleMapper mapper;

    @Override
    public List<ReminderRuleResponse> list(Long callerId, Long clanId, Long eventId) {
        owner(callerId, clanId);
        events.findVisibleById(clanId, eventId, true).orElseThrow(EventAuthorization::notFound);
        return rules.findByEventIdOrderById(eventId).stream().map(mapper::toResponse).toList();
    }

    @Override
    @Transactional
    public ReminderRuleResponse create(Long callerId, Long clanId, Long eventId, ReminderRuleRequest request) {
        owner(callerId, clanId);
        Event event = current(clanId, eventId, request.expectedEventVersion());
        NotificationRule rule = NotificationRule.builder().event(event).channel(NotificationChannel.IN_APP).build();
        apply(rule, request);
        return mapper.toResponse(rules.saveAndFlush(rule));
    }

    @Override
    @Transactional
    public ReminderRuleResponse update(Long callerId, Long clanId, Long eventId, Long ruleId, ReminderRuleRequest request) {
        owner(callerId, clanId);
        current(clanId, eventId, request.expectedEventVersion());
        NotificationRule rule = rules.findByIdAndEventId(ruleId, eventId).orElseThrow(NotificationException::notFound);
        if (request.expectedVersion() == null || rule.getVersion() != request.expectedVersion()) {
            throw NotificationException.versionConflict();
        }
        apply(rule, request);
        // Even a same-value replacement consumes its expected version.
        rule.setUpdatedAt(rule.getUpdatedAt().plusNanos(1000));
        rules.flush();
        return mapper.toResponse(rule);
    }

    private void owner(Long callerId, Long clanId) {
        auth.requireWrite(auth.caller(callerId), auth.clan(clanId));
    }

    private Event current(Long clanId, Long eventId, long version) {
        EventAuthorization.requireId(eventId);
        Event event = guard.lock(clanId, eventId);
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
