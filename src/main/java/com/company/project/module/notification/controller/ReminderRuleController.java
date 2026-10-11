package com.company.project.module.notification.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.event.dto.request.EventListRequest;
import com.company.project.module.notification.dto.request.ReminderRuleRequest;
import com.company.project.module.notification.dto.response.ReminderRuleResponse;
import com.company.project.module.notification.service.ReminderRuleService;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/clans/{clanId}/events/{eventId}/notification-rules")
public class ReminderRuleController {
    private final ReminderRuleService service;

    @GetMapping
    public ApiResponse<List<ReminderRuleResponse>> list(@AuthenticationPrincipal Long callerId,
            @PathVariable Long clanId, @PathVariable Long eventId, @RequestParam MultiValueMap<String, String> query) {
        EventListRequest.requireParameters(query, Set.of());
        return ApiResponse.success(service.list(callerId, clanId, eventId));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ReminderRuleResponse> create(@AuthenticationPrincipal Long callerId,
            @PathVariable Long clanId, @PathVariable Long eventId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody JsonNode body) {
        EventListRequest.requireParameters(query, Set.of());
        return ApiResponse.created(service.create(callerId, clanId, eventId, ReminderRuleRequest.fromJson(body, false)));
    }

    @PutMapping("/{ruleId}")
    public ApiResponse<ReminderRuleResponse> update(@AuthenticationPrincipal Long callerId,
            @PathVariable Long clanId, @PathVariable Long eventId, @PathVariable Long ruleId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody JsonNode body) {
        EventListRequest.requireParameters(query, Set.of());
        return ApiResponse.success(service.update(callerId, clanId, eventId, ruleId, ReminderRuleRequest.fromJson(body, true)));
    }
}
