package com.company.project.module.subscription.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.subscription.dto.response.ClanSubscriptionResponse;
import com.company.project.module.subscription.dto.response.SubscriptionOrderResponse;
import com.company.project.module.subscription.dto.response.SubscriptionPlanResponse;
import com.company.project.module.subscription.dto.response.SubscriptionUsageResponse;
import com.company.project.module.subscription.dto.response.VnpayIpnResponse;
import com.company.project.module.subscription.service.SubscriptionService;
import com.company.project.module.subscription.validator.SubscriptionInput;
import jakarta.servlet.http.HttpServletRequest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class SubscriptionController {
    private final SubscriptionService service;

    @GetMapping("/subscriptions")
    public ApiResponse<List<SubscriptionPlanResponse>> plans() {
        return ApiResponse.success(service.plans());
    }

    @GetMapping("/restoration-packages")
    public ApiResponse<List<SubscriptionPlanResponse>> restorationPackages() {
        return ApiResponse.success(service.restorationPackages());
    }

    @GetMapping("/subscriptions/{code}")
    public ApiResponse<SubscriptionPlanResponse> plan(@PathVariable String code) {
        return ApiResponse.success(service.plan(code));
    }

    @PostMapping("/clans/{clanId}/subscription-orders")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SubscriptionOrderResponse> create(@PathVariable Long clanId,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @RequestHeader(value = "Content-Type", required = false) String contentType,
            @RequestBody String body, HttpServletRequest request) {
        SubscriptionInput.contentType(contentType);
        return ApiResponse.created(service.create(clanId, SubscriptionInput.order(body), key, request.getRemoteAddr()));
    }

    @PostMapping("/clans/{clanId}/restoration-package-orders")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SubscriptionOrderResponse> createRestorationPackageOrder(@PathVariable Long clanId,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @RequestHeader(value = "Content-Type", required = false) String contentType,
            @RequestBody String body, HttpServletRequest request) {
        SubscriptionInput.contentType(contentType);
        return ApiResponse.created(service.createRestorationPackageOrder(clanId,
                SubscriptionInput.order(body), key, request.getRemoteAddr()));
    }

    @GetMapping("/clans/{clanId}/subscription-orders")
    public ApiResponse<PageResponse<SubscriptionOrderResponse>> clanOrders(
            @PathVariable Long clanId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        return ApiResponse.success(service.clanOrders(clanId, page, size, request.getRemoteAddr()));
    }

    @GetMapping("/me/subscription-orders")
    public ApiResponse<PageResponse<SubscriptionOrderResponse>> orders(
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        return ApiResponse.success(service.orders(page, size, request.getRemoteAddr()));
    }

    @GetMapping("/me/subscription-orders/{orderId}")
    public ApiResponse<SubscriptionOrderResponse> order(@PathVariable Long orderId, HttpServletRequest request) {
        return ApiResponse.success(service.order(orderId, request.getRemoteAddr()));
    }

    @PostMapping("/me/subscription-orders/{orderId}/cancel")
    public ApiResponse<SubscriptionOrderResponse> cancel(@PathVariable Long orderId,
            @RequestHeader(value = "Content-Type", required = false) String contentType,
            @RequestBody String body) {
        SubscriptionInput.contentType(contentType);
        return ApiResponse.success(service.cancel(orderId, SubscriptionInput.cancel(body).version()));
    }

    @GetMapping("/clans/{clanId}/subscription-orders/{orderId}")
    public ApiResponse<SubscriptionOrderResponse> clanOrder(@PathVariable Long clanId,
            @PathVariable Long orderId, HttpServletRequest request) {
        return ApiResponse.success(service.clanOrder(clanId, orderId, request.getRemoteAddr()));
    }

    @PostMapping("/clans/{clanId}/subscription-orders/{orderId}/cancel")
    public ApiResponse<SubscriptionOrderResponse> cancelClanOrder(@PathVariable Long clanId,
            @PathVariable Long orderId,
            @RequestHeader(value = "Content-Type", required = false) String contentType,
            @RequestBody String body) {
        SubscriptionInput.contentType(contentType);
        return ApiResponse.success(service.cancelClanOrder(clanId, orderId, SubscriptionInput.cancel(body).version()));
    }

    @PostMapping("/clans/{clanId}/subscription/cancel")
    public ApiResponse<ClanSubscriptionResponse> cancelSubscription(@PathVariable Long clanId,
            @RequestHeader(value = "Content-Type", required = false) String contentType,
            @RequestBody String body) {
        SubscriptionInput.contentType(contentType);
        return ApiResponse.success(service.cancelSubscription(clanId, SubscriptionInput.cancelSubscription(body)));
    }

    @GetMapping("/clans/{clanId}/subscription")
    public ApiResponse<ClanSubscriptionResponse> subscription(@PathVariable Long clanId) {
        return ApiResponse.success(service.subscription(clanId));
    }

    @GetMapping("/clans/{clanId}/subscription/usage")
    public ApiResponse<SubscriptionUsageResponse> usage(@PathVariable Long clanId) {
        return ApiResponse.success(service.usage(clanId));
    }

    @GetMapping("/subscriptions/payments/ipn")
    public ResponseEntity<VnpayIpnResponse> ipn(@RequestParam MultiValueMap<String, String> query) {
        Map<String, String> fields = new HashMap<>();
        for (var item : query.entrySet()) {
            if (item.getValue().size() != 1) {
                return ResponseEntity.ok().header("Cache-Control", "no-store")
                        .body(new VnpayIpnResponse("97", "Invalid notification"));
            }
            fields.put(item.getKey(), item.getValue().get(0));
        }
        try {
            return ResponseEntity.ok().header("Cache-Control", "no-store").body(service.ipn(fields));
        } catch (Exception ex) {
            return ResponseEntity.ok().header("Cache-Control", "no-store")
                    .body(new VnpayIpnResponse("99", "Unable to record notification"));
        }
    }
}
