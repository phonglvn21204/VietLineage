package com.company.project.module.event.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.event.dto.request.EventListRequest;
import com.company.project.module.event.dto.request.GenerateAnniversaryRequest;
import com.company.project.module.event.dto.response.AnniversaryPreviewResponse;
import com.company.project.module.event.dto.response.EventResponse;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.service.AnniversaryService;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/clans/{clanId}/members/{memberId}/anniversaries")
public class AnniversaryController {
    private final AnniversaryService service;

    @GetMapping
    public ApiResponse<AnniversaryPreviewResponse> preview(@AuthenticationPrincipal Long callerId,
            @PathVariable Long clanId, @PathVariable Long memberId, @RequestParam MultiValueMap<String, String> query) {
        EventListRequest.requireParameters(query, Set.of("year"));
        String value = query.getFirst("year");
        if (value == null || !value.matches("[0-9]{4}")) {
            throw EventException.invalidRequest();
        }
        return ApiResponse.success(service.preview(callerId, clanId, memberId, Integer.parseInt(value)));
    }

    @PostMapping
    public ApiResponse<List<EventResponse>> generate(@AuthenticationPrincipal Long callerId,
            @PathVariable Long clanId, @PathVariable Long memberId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody JsonNode body) {
        EventListRequest.requireParameters(query, Set.of());
        return ApiResponse.success(service.generate(callerId, clanId, memberId, GenerateAnniversaryRequest.fromJson(body)));
    }
}
