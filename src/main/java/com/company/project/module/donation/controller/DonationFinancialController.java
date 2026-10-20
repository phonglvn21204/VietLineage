package com.company.project.module.donation.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.donation.dto.request.DonationFinancialRequest;
import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.dto.response.DonationCommandResponse;
import com.company.project.module.donation.dto.response.DonationEntryResponse;
import com.company.project.module.donation.dto.response.DonationInstructionsResponse;
import com.company.project.module.donation.dto.response.DonationRefundResponse;
import com.company.project.module.donation.dto.response.DonationResponse;
import com.company.project.module.donation.dto.response.DonationSummaryResponse;
import com.company.project.module.donation.enums.DonationFinancialAction;
import com.company.project.module.donation.service.DonationFinancialService;
import com.company.project.module.donation.support.DonationHttpInput;
import com.company.project.module.donation.support.DonationJsonInput;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class DonationFinancialController {
    private final DonationFinancialService service;
    private final DonationJsonInput json;
    private final DonationHttpInput http;

    @PostMapping("/clans/{clanId}/donation-campaigns/{campaignId}/donations")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DonationCommandResponse> create(@AuthenticationPrincipal Long userId,
            @PathVariable Long clanId, @PathVariable Long campaignId, @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        var action = DonationFinancialAction.CREATE_DONATION;
        return ApiResponse.created(service.create(userId, clanId, campaignId, http.key(headers), read(raw, action)));
    }

    private DonationFinancialRequest read(String raw, DonationFinancialAction action) {
        return DonationFinancialRequest.fromJson(json.read(raw, DonationFinancialRequest.fields(action)), action);
    }

    @PostMapping("/donations/{id}/reviews")
    public ApiResponse<DonationCommandResponse> review(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        var action = DonationFinancialAction.REVIEW;
        return ApiResponse.success(service.command(userId, id, null, action, http.key(headers), read(raw, action)));
    }

    @PostMapping("/donations/{id}/refund-requests")
    public ApiResponse<DonationCommandResponse> requestRefund(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        var action = DonationFinancialAction.REQUEST_REFUND;
        return ApiResponse.success(service.command(userId, id, null, action, http.key(headers), read(raw, action)));
    }

    @PostMapping("/donations/{id}/refund-requests/{child}/review")
    public ApiResponse<DonationCommandResponse> approveRefund(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @PathVariable Long child, @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        var action = DonationFinancialAction.APPROVE_REFUND;
        return ApiResponse.success(service.command(userId, id, child, action, http.key(headers), read(raw, action)));
    }

    @PostMapping("/donations/{id}/refund-requests/{child}/withdraw")
    public ApiResponse<DonationCommandResponse> withdraw(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @PathVariable Long child, @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        var action = DonationFinancialAction.WITHDRAW_REFUND;
        return ApiResponse.success(service.command(userId, id, child, action, http.key(headers), read(raw, action)));
    }

    @PostMapping("/donations/{id}/refund-requests/{child}/release")
    public ApiResponse<DonationCommandResponse> release(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @PathVariable Long child, @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        var action = DonationFinancialAction.RELEASE_REFUND;
        return ApiResponse.success(service.command(userId, id, child, action, http.key(headers), read(raw, action)));
    }

    @PostMapping("/donations/{id}/refund-requests/{child}/transfers")
    public ApiResponse<DonationCommandResponse> transfer(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @PathVariable Long child, @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        var action = DonationFinancialAction.RECORD_REFUND;
        return ApiResponse.success(service.command(userId, id, child, action, http.key(headers), read(raw, action)));
    }

    @PostMapping("/donations/{id}/issues")
    public ApiResponse<DonationCommandResponse> issue(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        var action = DonationFinancialAction.OPEN_ISSUE;
        return ApiResponse.success(service.command(userId, id, null, action, http.key(headers), read(raw, action)));
    }

    @PostMapping("/donations/{id}/issues/{child}/review")
    public ApiResponse<DonationCommandResponse> reviewIssue(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @PathVariable Long child, @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        var action = DonationFinancialAction.REVIEW_ISSUE;
        return ApiResponse.success(service.command(userId, id, child, action, http.key(headers), read(raw, action)));
    }

    @PostMapping("/donations/{id}/amount-consents")
    public ApiResponse<DonationCommandResponse> amountConsent(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        var action = DonationFinancialAction.AMOUNT_CONSENT;
        return ApiResponse.success(service.command(userId, id, null, action, http.key(headers), read(raw, action)));
    }

    @PostMapping("/donations/{id}/adjustments")
    public ApiResponse<DonationCommandResponse> adjust(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        var action = DonationFinancialAction.ADJUST;
        return ApiResponse.success(service.command(userId, id, null, action, http.key(headers), read(raw, action)));
    }

    @PostMapping("/donations/{id}/disposition-consents")
    public ApiResponse<DonationCommandResponse> disposition(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        var action = DonationFinancialAction.DISPOSITION;
        return ApiResponse.success(service.command(userId, id, null, action, http.key(headers), read(raw, action)));
    }

    @GetMapping("/donations/me")
    public ApiResponse<PageResponse<DonationResponse>> mine(@AuthenticationPrincipal Long userId,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.mine(userId, DonationListRequest.fromQuery(query, false)));
    }

    @GetMapping("/clans/{clanId}/donations")
    public ApiResponse<PageResponse<DonationResponse>> ledger(@AuthenticationPrincipal Long userId,
            @PathVariable Long clanId, @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.ledger(userId, clanId, DonationListRequest.fromQuery(query, false)));
    }

    @GetMapping("/donations/{id}")
    public ApiResponse<DonationResponse> detail(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @RequestParam MultiValueMap<String, String> query) {
        http.noQuery(query);
        return ApiResponse.success(service.detail(userId, id));
    }

    @GetMapping("/donations/{id}/transfer-instructions")
    public ApiResponse<DonationInstructionsResponse> instructions(@AuthenticationPrincipal Long userId,
            @PathVariable Long id, @RequestParam MultiValueMap<String, String> query) {
        http.noQuery(query);
        return ApiResponse.success(service.instructions(userId, id));
    }

    @GetMapping("/donations/{id}/history")
    public ApiResponse<PageResponse<DonationEntryResponse>> history(@AuthenticationPrincipal Long userId,
            @PathVariable Long id, @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.history(userId, id, DonationListRequest.fromQuery(query, false), false));
    }

    @GetMapping("/donations/{id}/issues")
    public ApiResponse<PageResponse<DonationEntryResponse>> issues(@AuthenticationPrincipal Long userId,
            @PathVariable Long id, @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.history(userId, id, DonationListRequest.fromQuery(query, false), true));
    }

    @GetMapping("/donations/{id}/refund-requests")
    public ApiResponse<PageResponse<DonationRefundResponse>> refunds(@AuthenticationPrincipal Long userId,
            @PathVariable Long id, @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.refunds(userId, id, DonationListRequest.fromQuery(query, false)));
    }

    @GetMapping("/clans/{clanId}/donation-campaigns/{id}/summary")
    public ApiResponse<DonationSummaryResponse> summary(@AuthenticationPrincipal Long userId,
            @PathVariable Long clanId, @PathVariable Long id, @RequestParam MultiValueMap<String, String> query) {
        http.noQuery(query);
        return ApiResponse.success(service.summary(userId, clanId, id));
    }
}
