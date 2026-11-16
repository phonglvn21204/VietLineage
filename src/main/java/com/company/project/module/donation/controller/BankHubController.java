package com.company.project.module.donation.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.donation.dto.request.BankHubLinkRequest;
import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.dto.response.BankHubAccountResponse;
import com.company.project.module.donation.dto.response.BankHubLinkResponse;
import com.company.project.module.donation.dto.response.BankHubStatusResponse;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.service.BankHubService;
import com.company.project.module.donation.support.DonationJsonInput;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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
@RequestMapping("/api/v1/clans/{clanId}/bank-hub")
@RequiredArgsConstructor
public class BankHubController {
    private final BankHubService service;
    private final DonationJsonInput input;

    @GetMapping
    public ApiResponse<BankHubStatusResponse> status(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query) {
        DonationListRequest.requireParameters(query, Set.of());
        return ApiResponse.success(service.status(userId, clanId));
    }

    @GetMapping("/accounts")
    public ApiResponse<PageResponse<BankHubAccountResponse>> accounts(@AuthenticationPrincipal Long userId,
            @PathVariable Long clanId, @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.accounts(userId, clanId, DonationListRequest.fromQuery(query, false)));
    }

    @PostMapping("/link-tokens")
    public ApiResponse<BankHubLinkResponse> link(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) String contentType, @RequestBody String raw) {
        requireJson(contentType);
        DonationListRequest.requireParameters(query, Set.of());
        return ApiResponse.success(service.createLink(userId, clanId, BankHubLinkRequest.fromJson(
                input.read(raw, Set.of("expectedVersion", "purpose", "accountId")))));
    }

    @PostMapping("/accounts/{id}/refresh")
    public ApiResponse<BankHubAccountResponse> refresh(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @PathVariable Long id, @RequestParam MultiValueMap<String, String> query,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) String contentType, @RequestBody String raw) {
        requireJson(contentType);
        DonationListRequest.requireParameters(query, Set.of());
        long version = DonationJsonInput.version(input.read(raw, Set.of("expectedVersion")), "expectedVersion");
        return ApiResponse.success(service.refresh(userId, clanId, id, version));
    }

    private void requireJson(String value) {
        try {
            if (value == null || !MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(value))) {
                throw DonationException.unsupportedMediaType();
            }
        } catch (IllegalArgumentException invalid) {
            throw DonationException.unsupportedMediaType();
        }
    }
}
