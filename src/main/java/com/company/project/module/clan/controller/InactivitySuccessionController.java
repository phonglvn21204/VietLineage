package com.company.project.module.clan.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.clan.validator.InactivitySuccessionInput;
import com.fasterxml.jackson.databind.JsonNode;
import com.company.project.module.clan.dto.response.InactivitySuccessionResponse;
import com.company.project.module.clan.service.InactivitySuccessionService;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping("/api/v1/clans/{clanId}/inactivity-succession")
public class InactivitySuccessionController {
    private final InactivitySuccessionService service;
    @GetMapping
    public ApiResponse<InactivitySuccessionResponse> get(@PathVariable Long clanId) {
        return ApiResponse.success(service.get(clanId));
    }
    @PutMapping
    public ApiResponse<InactivitySuccessionResponse> configure(@PathVariable Long clanId,
            @RequestBody JsonNode input) {
        return ApiResponse.success(service.configure(clanId, InactivitySuccessionInput.configuration(input)));
    }
    @PostMapping("/consent")
    public ApiResponse<InactivitySuccessionResponse> consent(@PathVariable Long clanId,
            @RequestBody JsonNode input) {
        return ApiResponse.success(service.consent(clanId, InactivitySuccessionInput.consent(input)));
    }
    @PostMapping("/check-in")
    public ApiResponse<InactivitySuccessionResponse> checkIn(@PathVariable Long clanId) {
        return ApiResponse.success(service.checkIn(clanId));
    }
    @DeleteMapping
    public ApiResponse<InactivitySuccessionResponse> disable(@PathVariable Long clanId,
            @RequestParam @Min(0) long expectedVersion) {
        return ApiResponse.success(service.disable(clanId, expectedVersion));
    }
}
