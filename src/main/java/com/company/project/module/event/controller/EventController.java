package com.company.project.module.event.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.event.dto.request.CreateEventRequest;
import com.company.project.module.event.dto.request.EventListRequest;
import com.company.project.module.event.dto.request.EventVersionRequest;
import com.company.project.module.event.dto.request.UpdateEventRequest;
import com.company.project.module.event.dto.response.EventResponse;
import com.company.project.module.event.dto.response.EventSummaryResponse;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.service.EventService;
import com.company.project.module.event.dto.response.EventResponsibleResponse;
import com.company.project.module.event.validator.EventResponsibleInput;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequestMapping("/api/v1/clans/{clanId}/events")
@RequiredArgsConstructor
public class EventController {
    private final EventService service;

    @GetMapping("/responsible-candidates")
    public ApiResponse<PageResponse<EventResponsibleResponse>> responsibleCandidates(
            @AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.responsibleCandidates(userId, clanId, EventResponsibleInput.page(query)));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<EventResponse> create(
            @AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody JsonNode body) {
        noQuery(query);
        return ApiResponse.created(service.create(userId, clanId, CreateEventRequest.fromJson(body)));
    }

    @GetMapping
    public ApiResponse<PageResponse<EventSummaryResponse>> list(
            @AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.list(userId, clanId, EventListRequest.fromQuery(query)));
    }

    @GetMapping("/{eventId}")
    public ApiResponse<EventResponse> detail(
            @AuthenticationPrincipal Long userId, @PathVariable Long clanId, @PathVariable Long eventId,
            @RequestParam MultiValueMap<String, String> query) {
        noQuery(query);
        return ApiResponse.success(service.detail(userId, clanId, eventId));
    }

    @PatchMapping("/{eventId}")
    public ApiResponse<EventResponse> update(
            @AuthenticationPrincipal Long userId, @PathVariable Long clanId, @PathVariable Long eventId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody JsonNode body) {
        noQuery(query);
        return ApiResponse.success(service.update(userId, clanId, eventId, UpdateEventRequest.fromJson(body)));
    }

    @PostMapping("/{eventId}/publish")
    public ApiResponse<EventResponse> publish(
            @AuthenticationPrincipal Long userId, @PathVariable Long clanId, @PathVariable Long eventId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody JsonNode body) {
        noQuery(query);
        return ApiResponse.success(service.publish(userId, clanId, eventId, EventVersionRequest.fromJson(body)));
    }

    @PostMapping("/{eventId}/cancel")
    public ApiResponse<EventResponse> cancel(
            @AuthenticationPrincipal Long userId, @PathVariable Long clanId, @PathVariable Long eventId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody JsonNode body) {
        noQuery(query);
        return ApiResponse.success(service.cancel(userId, clanId, eventId, EventVersionRequest.fromJson(body)));
    }

    @DeleteMapping("/{eventId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal Long userId, @PathVariable Long clanId, @PathVariable Long eventId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) JsonNode body) {
        if (body != null) {
            throw EventException.invalidRequest();
        }
        service.delete(userId, clanId, eventId, EventListRequest.deleteVersion(query));
    }

    private void noQuery(MultiValueMap<String, String> query) {
        EventListRequest.requireParameters(query, Set.of());
    }
}
