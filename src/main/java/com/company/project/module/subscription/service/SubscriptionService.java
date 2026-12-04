package com.company.project.module.subscription.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.subscription.dto.request.CreateSubscriptionOrderRequest;
import com.company.project.module.subscription.dto.response.ClanSubscriptionResponse;
import com.company.project.module.subscription.dto.response.SubscriptionOrderResponse;
import com.company.project.module.subscription.dto.response.SubscriptionPlanResponse;
import com.company.project.module.subscription.dto.response.SubscriptionUsageResponse;
import com.company.project.module.subscription.dto.response.VnpayIpnResponse;
import java.util.List;
import java.util.Map;

public interface SubscriptionService {
    List<SubscriptionPlanResponse> plans();
    List<SubscriptionPlanResponse> restorationPackages();
    SubscriptionPlanResponse plan(String code);
    SubscriptionOrderResponse create(Long clanId, CreateSubscriptionOrderRequest request, String key, String clientIp);
    SubscriptionOrderResponse createRestorationPackageOrder(Long clanId, CreateSubscriptionOrderRequest request,
            String key, String clientIp);
    PageResponse<SubscriptionOrderResponse> orders(int page, int size, String clientIp);
    PageResponse<SubscriptionOrderResponse> clanOrders(Long clanId, int page, int size, String clientIp);
    SubscriptionOrderResponse order(Long orderId, String clientIp);
    SubscriptionOrderResponse cancel(Long orderId, long version);
    SubscriptionOrderResponse clanOrder(Long clanId, Long orderId, String clientIp);
    SubscriptionOrderResponse cancelClanOrder(Long clanId, Long orderId, long version);
    ClanSubscriptionResponse cancelSubscription(Long clanId, long periodId);
    ClanSubscriptionResponse subscription(Long clanId);
    SubscriptionUsageResponse usage(Long clanId);
    VnpayIpnResponse ipn(Map<String, String> fields);
}
