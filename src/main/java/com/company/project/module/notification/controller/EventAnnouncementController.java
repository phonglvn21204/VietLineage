package com.company.project.module.notification.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.notification.dto.request.EventAnnouncementRequest;
import com.company.project.module.notification.dto.response.EventAnnouncementResponse;
import com.company.project.module.notification.service.ReminderRuleService;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/clans/{clanId}/events/{eventId}/announcements")
public class EventAnnouncementController {
    private final ReminderRuleService service;

    @PostMapping
    public ApiResponse<EventAnnouncementResponse> announce(@AuthenticationPrincipal Long callerId,
            @PathVariable Long clanId, @PathVariable Long eventId, @RequestBody JsonNode body) {
        return ApiResponse.success(service.announce(callerId, clanId, eventId, EventAnnouncementRequest.fromJson(body)));
    }
}
