package com.company.project.module.donation.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.donation.dto.response.SandboxRefundResponse;
import com.company.project.module.donation.service.DonationSandboxRefundService;
import com.company.project.module.donation.support.DonationHttpInput;
import com.company.project.module.donation.support.DonationJsonInput;
import com.company.project.module.donation.validator.SandboxRefundValidator;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpHeaders;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/donations/{donationId}/refund-requests/{requestId}/sandbox-transfers")
@RequiredArgsConstructor
public class DonationSandboxRefundController {
    private final DonationSandboxRefundService service;
    private final DonationHttpInput http;
    private final DonationJsonInput json;

    @PostMapping
    public ApiResponse<SandboxRefundResponse> initiate(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long donationId,
            @PathVariable Long requestId,
            @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query,
            @RequestBody String raw) {
        http.mutation(headers, query);
        return ApiResponse.success(
                service.initiate(
                        caller,
                        donationId,
                        requestId,
                        http.key(headers),
                        SandboxRefundValidator.read(
                                json.read(
                                        raw,
                                        Set.of(
                                                "expectedVersion",
                                                "expectedRequestVersion",
                                                "amount")))));
    }

    @GetMapping
    public ApiResponse<List<SandboxRefundResponse>> list(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long donationId,
            @PathVariable Long requestId,
            @RequestParam MultiValueMap<String, String> query) {
        http.noQuery(query);
        return ApiResponse.success(service.list(caller, donationId, requestId));
    }
}
