package com.company.project.module.notification.service;

import com.company.project.module.notification.dto.request.ReminderRuleRequest;
import com.company.project.module.notification.dto.response.ReminderRuleResponse;

import java.util.List;

public interface ReminderRuleService {
    List<ReminderRuleResponse> list(Long callerId, Long clanId, Long eventId);
    ReminderRuleResponse create(Long callerId, Long clanId, Long eventId, ReminderRuleRequest request);
    ReminderRuleResponse update(Long callerId, Long clanId, Long eventId, Long ruleId, ReminderRuleRequest request);
}
