package com.company.project.module.notification.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.event.dto.request.EventListRequest;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.notification.dto.request.NotificationPreferenceRequest;
import com.company.project.module.notification.dto.response.EventNotificationResponse;
import com.company.project.module.notification.dto.response.NotificationPreferenceResponse;
import com.company.project.module.notification.exception.NotificationException;
import com.company.project.module.notification.service.EventNotificationService;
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
@RequestMapping("/api/v1/notifications")
public class EventNotificationController {
    private final EventNotificationService service;

    @GetMapping("/preferences")
    public ApiResponse<List<NotificationPreferenceResponse>> preferences(@AuthenticationPrincipal Long callerId,
            @RequestParam MultiValueMap<String, String> query) {
        EventListRequest.requireParameters(query, Set.of());
        return ApiResponse.success(service.preferences(callerId));
    }

    @PutMapping("/preferences/{eventType}")
    public ApiResponse<NotificationPreferenceResponse> preference(@AuthenticationPrincipal Long callerId,
            @PathVariable EventType eventType, @RequestParam MultiValueMap<String, String> query, @RequestBody JsonNode body) {
        EventListRequest.requireParameters(query, Set.of());
        return ApiResponse.success(service.preference(callerId, eventType, NotificationPreferenceRequest.fromJson(body)));
    }

    @GetMapping
    public ApiResponse<PageResponse<EventNotificationResponse>> inbox(@AuthenticationPrincipal Long callerId,
            @RequestParam MultiValueMap<String, String> query) {
        EventListRequest.requireParameters(query, Set.of("page", "size"));
        var paging = EventListRequest.fromQuery(query);
        return ApiResponse.success(service.inbox(callerId, paging.page(), paging.size()));
    }

    @PostMapping("/{notificationId}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@AuthenticationPrincipal Long callerId, @PathVariable Long notificationId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) JsonNode body) {
        EventListRequest.requireParameters(query, Set.of());
        if (body != null) {
            throw NotificationException.invalidRequest();
        }
        service.read(callerId, notificationId);
    }
}
