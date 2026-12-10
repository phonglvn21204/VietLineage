package com.company.project.module.event.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.event.dto.request.RecurrenceRequest;
import com.company.project.module.event.dto.response.RecurrenceResponse;
import com.company.project.module.event.service.EventRecurrenceService;
import com.company.project.module.event.support.EventJsonInput;
import com.company.project.module.event.support.RecurrenceSchedule;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.Set;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/clans/{clanId}/event-recurrences")
public class EventRecurrenceController {
    private final EventRecurrenceService service;

    @PostMapping("/preview")
    public ApiResponse<RecurrenceSchedule.Batch> preview(@AuthenticationPrincipal Long callerId,
            @PathVariable Long clanId, @RequestBody JsonNode body) {
        return ApiResponse.success(service.preview(callerId, clanId, RecurrenceRequest.fromJson(body)));
    }

    @PostMapping
    public ApiResponse<RecurrenceResponse.Generation> create(@AuthenticationPrincipal Long callerId,
            @PathVariable Long clanId, @RequestBody JsonNode body) {
        return ApiResponse.success(service.create(callerId, clanId, RecurrenceRequest.fromJson(body)));
    }

    @GetMapping
    public ApiResponse<PageResponse<RecurrenceResponse>> list(@AuthenticationPrincipal Long callerId,
            @PathVariable Long clanId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(service.list(callerId, clanId, page, size));
    }

    @PostMapping("/{id}/generate")
    public ApiResponse<RecurrenceResponse.Generation> generate(@AuthenticationPrincipal Long callerId,
            @PathVariable Long clanId, @PathVariable Long id, @RequestBody JsonNode body) {
        EventJsonInput.object(body, Set.of("expectedVersion", "through"), 2);
        return ApiResponse.success(service.generate(callerId, clanId, id, EventJsonInput.version(body),
                RecurrenceRequest.date(body, "through")));
    }

    @PostMapping("/{id}/stop")
    public ApiResponse<RecurrenceResponse> stop(@AuthenticationPrincipal Long callerId,
            @PathVariable Long clanId, @PathVariable Long id, @RequestBody JsonNode body) {
        EventJsonInput.object(body, Set.of("expectedVersion"), 1);
        return ApiResponse.success(service.stop(callerId, clanId, id, EventJsonInput.version(body)));
    }
}
