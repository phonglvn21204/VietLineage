package com.company.project.module.donation.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.donation.dto.request.CampaignCommandRequest;
import com.company.project.module.donation.dto.request.CampaignRequest;
import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.dto.request.FundAccountRequest;
import com.company.project.module.donation.dto.response.DonationCampaignResponse;
import com.company.project.module.donation.dto.response.FundAccountResponse;
import com.company.project.module.donation.enums.DonationCampaignStatus;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.service.DonationCampaignService;
import com.company.project.module.donation.service.FundAccountService;
import com.company.project.module.donation.support.DonationJsonInput;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashSet;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/clans/{clanId}")
@RequiredArgsConstructor
public class DonationConfigurationController {
    private static final Set<String> CAMPAIGN_FIELDS = Set.of("name", "purpose", "cancellationRules", "supportContact",
            "eventId", "fundAccountId", "expectedFundAccountVersion", "currency", "targetAmount", "opensAt", "closesAt");
    private final FundAccountService accounts;
    private final DonationCampaignService campaigns;
    private final DonationJsonInput input;

    @PostMapping("/fund-accounts")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<FundAccountResponse> createAccount(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) String contentType, @RequestBody String raw) {
        jsonContentType(contentType);
        noQuery(query);
        JsonNode body = input.read(raw, Set.of("bankSource", "accountNumber", "holderName", "enabled"));
        return ApiResponse.created(accounts.create(userId, clanId, FundAccountRequest.fromJson(body, false)));
    }

    @PatchMapping("/fund-accounts/{id}")
    public ApiResponse<FundAccountResponse> updateAccount(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @PathVariable Long id, @RequestParam MultiValueMap<String, String> query,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) String contentType, @RequestBody String raw) {
        jsonContentType(contentType);
        noQuery(query);
        JsonNode body = input.read(raw, Set.of("expectedVersion", "holderName", "enabled"));
        return ApiResponse.success(accounts.update(userId, clanId, id, FundAccountRequest.fromJson(body, true)));
    }

    @GetMapping("/fund-accounts")
    public ApiResponse<PageResponse<FundAccountResponse>> listAccounts(@AuthenticationPrincipal Long userId,
            @PathVariable Long clanId, @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(accounts.list(userId, clanId, DonationListRequest.fromQuery(query, false)));
    }

    @PostMapping("/donation-campaigns")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DonationCampaignResponse> createCampaign(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) String contentType, @RequestBody String raw) {
        jsonContentType(contentType);
        noQuery(query);
        return ApiResponse.created(campaigns.create(userId, clanId, CampaignRequest.fromJson(input.read(raw, CAMPAIGN_FIELDS), false)));
    }

    @PatchMapping("/donation-campaigns/{id}")
    public ApiResponse<DonationCampaignResponse> updateCampaign(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @PathVariable Long id, @RequestParam MultiValueMap<String, String> query,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) String contentType, @RequestBody String raw) {
        jsonContentType(contentType);
        noQuery(query);
        Set<String> fields = new HashSet<>(CAMPAIGN_FIELDS);
        fields.add("expectedVersion");
        return ApiResponse.success(campaigns.update(userId, clanId, id, CampaignRequest.fromJson(input.read(raw, fields), true)));
    }

    @GetMapping("/donation-campaigns")
    public ApiResponse<PageResponse<DonationCampaignResponse>> listCampaigns(@AuthenticationPrincipal Long userId,
            @PathVariable Long clanId, @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(campaigns.list(userId, clanId, DonationListRequest.fromQuery(query, true)));
    }

    @GetMapping("/donation-campaigns/{id}")
    public ApiResponse<DonationCampaignResponse> detail(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @PathVariable Long id, @RequestParam MultiValueMap<String, String> query) {
        noQuery(query);
        return ApiResponse.success(campaigns.detail(userId, clanId, id));
    }

    @PostMapping("/donation-campaigns/{id}/open")
    public ApiResponse<DonationCampaignResponse> open(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @PathVariable Long id, @RequestParam MultiValueMap<String, String> query,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) String contentType, @RequestBody String raw) {
        jsonContentType(contentType);
        return command(userId, clanId, id, query, raw, DonationCampaignStatus.OPEN);
    }

    @PostMapping("/donation-campaigns/{id}/close")
    public ApiResponse<DonationCampaignResponse> close(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @PathVariable Long id, @RequestParam MultiValueMap<String, String> query,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) String contentType, @RequestBody String raw) {
        jsonContentType(contentType);
        return command(userId, clanId, id, query, raw, DonationCampaignStatus.CLOSED);
    }

    @PostMapping("/donation-campaigns/{id}/cancel")
    public ApiResponse<DonationCampaignResponse> cancel(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @PathVariable Long id, @RequestParam MultiValueMap<String, String> query,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) String contentType, @RequestBody String raw) {
        jsonContentType(contentType);
        return command(userId, clanId, id, query, raw, DonationCampaignStatus.CANCELLED);
    }

    private ApiResponse<DonationCampaignResponse> command(Long userId, Long clanId, Long id,
            MultiValueMap<String, String> query, String raw, DonationCampaignStatus target) {
        noQuery(query);
        boolean cancel = target == DonationCampaignStatus.CANCELLED;
        JsonNode body = input.read(raw, cancel ? Set.of("expectedVersion", "reason") : Set.of("expectedVersion"));
        return ApiResponse.success(campaigns.command(userId, clanId, id, CampaignCommandRequest.fromJson(body, cancel), target));
    }

    private void noQuery(MultiValueMap<String, String> query) {
        DonationListRequest.requireParameters(query, Set.of());
    }

    private void jsonContentType(String value) {
        try {
            if (value == null || !MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(value))) {
                throw DonationException.unsupportedMediaType();
            }
        } catch (IllegalArgumentException ex) {
            throw DonationException.unsupportedMediaType();
        }
    }
}
