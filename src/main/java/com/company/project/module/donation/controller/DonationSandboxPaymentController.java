package com.company.project.module.donation.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.donation.dto.response.SandboxPaymentResponse;
import com.company.project.module.donation.dto.response.SandboxPaymentStateResponse;
import com.company.project.module.donation.service.DonationSandboxPaymentService;
import com.company.project.module.donation.support.DonationHttpInput;
import com.company.project.module.donation.support.DonationJsonInput;
import com.company.project.module.donation.validator.SandboxPaymentValidator;
import java.util.Set;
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

@RestController
@RequestMapping("/api/v1/donations/{donationId}/sandbox-payments")
@RequiredArgsConstructor
public class DonationSandboxPaymentController {
    private final DonationSandboxPaymentService service;
    private final DonationHttpInput http;
    private final DonationJsonInput json;

    @GetMapping
    public ApiResponse<SandboxPaymentStateResponse> state(@AuthenticationPrincipal Long caller,
            @PathVariable Long donationId, @RequestParam MultiValueMap<String, String> query) {
        http.noQuery(query);
        return ApiResponse.success(service.state(caller, donationId));
    }

    @PostMapping
    public ApiResponse<SandboxPaymentResponse> initiate(@AuthenticationPrincipal Long caller,
            @PathVariable Long donationId, @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        return ApiResponse.success(service.initiate(caller, donationId, http.key(headers),
                SandboxPaymentValidator.read(json.read(raw, Set.of("expectedVersion", "senderAccountNumber")))));
    }
}
