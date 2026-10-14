package com.company.project.module.donation.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.dto.response.DonationNoticeResponse;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.service.DonationNotificationService;
import com.company.project.module.donation.support.DonationHttpInput;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/donations/notifications")
public class DonationNotificationController {
    private final DonationNotificationService service;
    private final DonationHttpInput input;

    @GetMapping
    public ApiResponse<PageResponse<DonationNoticeResponse>> inbox(@AuthenticationPrincipal Long callerId,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.inbox(callerId, DonationListRequest.fromQuery(query, false)));
    }

    @GetMapping("/unread-count")
    public ApiResponse<Long> unread(@AuthenticationPrincipal Long callerId, @RequestParam MultiValueMap<String, String> query) {
        input.noQuery(query);
        return ApiResponse.success(service.unread(callerId));
    }

    @PostMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@AuthenticationPrincipal Long callerId, @PathVariable Long id,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) JsonNode body) {
        input.noQuery(query);
        if (body != null) {
            throw DonationException.invalidRequest();
        }
        service.read(callerId, id);
    }
}
