package com.company.project.module.subscription.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.subscription.dto.request.AdminPlanTerms;
import com.company.project.module.subscription.dto.request.AdminSettingsTerms;
import com.company.project.module.subscription.dto.response.AdminClanSubscriptionResponse;
import com.company.project.module.subscription.dto.response.AdminOrderDetailResponse;
import com.company.project.module.subscription.dto.response.AdminOrderResponse;
import com.company.project.module.subscription.dto.response.AdminPaymentEventResponse;
import com.company.project.module.subscription.dto.response.AdminPlanResponse;
import com.company.project.module.subscription.dto.response.AdminPreviewResponse;
import com.company.project.module.subscription.dto.response.AdminRevisionResponse;
import com.company.project.module.subscription.dto.response.AdminSettingsResponse;
import com.company.project.module.subscription.service.SubscriptionAdminService;
import com.company.project.module.subscription.validator.PlatformAdminInput;
import com.company.project.module.subscription.validator.SubscriptionInput;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
public class SubscriptionAdminController {
    private final SubscriptionAdminService service;

    @GetMapping("/me")
    public ApiResponse<Long> me() {
        return ApiResponse.success(service.me());
    }

    @GetMapping("/subscription-plans")
    public ApiResponse<PageResponse<AdminPlanResponse>> plans(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(service.plans(page, size));
    }

    @GetMapping("/subscription-plans/{id}")
    public ApiResponse<AdminPlanResponse> plan(@PathVariable Long id) {
        return ApiResponse.success(service.plan(id));
    }

    @PostMapping("/subscription-plans")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AdminPlanResponse> create(@RequestBody String body,
            @RequestHeader("Content-Type") String type) {
        SubscriptionInput.contentType(type);
        return ApiResponse.created(service.create(PlatformAdminInput.plan(body, true)));
    }

    @PatchMapping("/subscription-plans/{id}")
    public ApiResponse<AdminPlanResponse> update(@PathVariable Long id, @RequestBody String body,
            @RequestHeader("Content-Type") String type) {
        SubscriptionInput.contentType(type);
        return ApiResponse.success(service.update(id, PlatformAdminInput.plan(body, false)));
    }

    @PostMapping("/subscription-plans/{id}/preview")
    public ApiResponse<AdminPreviewResponse> preview(@PathVariable Long id, @RequestBody String body,
            @RequestHeader("Content-Type") String type) {
        SubscriptionInput.contentType(type);
        return ApiResponse.success(service.previewPlan(id, PlatformAdminInput.plan(body, false)));
    }

    @GetMapping("/subscription-plans/{id}/revisions")
    public ApiResponse<PageResponse<AdminRevisionResponse<AdminPlanTerms>>> revisions(@PathVariable Long id,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(service.planRevisions(id, page, size));
    }

    @GetMapping("/subscription-settings")
    public ApiResponse<AdminSettingsResponse> settings() {
        return ApiResponse.success(service.settings());
    }

    @PatchMapping("/subscription-settings")
    public ApiResponse<AdminSettingsResponse> settings(@RequestBody String body,
            @RequestHeader("Content-Type") String type) {
        SubscriptionInput.contentType(type);
        return ApiResponse.success(service.updateSettings(PlatformAdminInput.settings(body)));
    }

    @PostMapping("/subscription-settings/preview")
    public ApiResponse<AdminPreviewResponse> previewSettings(@RequestBody String body,
            @RequestHeader("Content-Type") String type) {
        SubscriptionInput.contentType(type);
        return ApiResponse.success(service.previewSettings(PlatformAdminInput.settings(body)));
    }

    @GetMapping("/subscription-settings/revisions")
    public ApiResponse<PageResponse<AdminRevisionResponse<AdminSettingsTerms>>> settingsRevisions(
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(service.settingsRevisions(page, size));
    }

    @GetMapping("/subscription-orders")
    public ApiResponse<PageResponse<AdminOrderResponse>> orders(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String orderCode,
            @RequestParam(required = false) Long clanId,
            @RequestParam(required = false) Long buyerId,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return ApiResponse.success(service.orders(page, size, orderCode, clanId, buyerId, state,
                PlatformAdminInput.time(from), PlatformAdminInput.time(to)));
    }

    @GetMapping("/subscription-orders/{id}")
    public ApiResponse<AdminOrderDetailResponse> order(@PathVariable Long id) {
        return ApiResponse.success(service.order(id));
    }

    @GetMapping("/subscription-payment-events")
    public ApiResponse<PageResponse<AdminPaymentEventResponse>> paymentEvents(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String result,
            @RequestParam(required = false) Long orderId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return ApiResponse.success(service.paymentEvents(page, size, result, orderId,
                PlatformAdminInput.time(from), PlatformAdminInput.time(to)));
    }

    @GetMapping("/clans/{clanId}/subscription")
    public ApiResponse<AdminClanSubscriptionResponse> clanSubscription(@PathVariable Long clanId) {
        return ApiResponse.success(service.clanSubscription(clanId));
    }
}
