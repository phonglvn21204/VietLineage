package com.company.project.module.subscription.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.subscription.dto.request.AdminPlanCommand;
import com.company.project.module.subscription.dto.request.AdminPlanTerms;
import com.company.project.module.subscription.dto.request.AdminSettingsCommand;
import com.company.project.module.subscription.dto.request.AdminSettingsTerms;
import com.company.project.module.subscription.dto.response.AdminPlanResponse;
import com.company.project.module.subscription.dto.response.AdminPreviewResponse;
import com.company.project.module.subscription.dto.response.AdminRevisionResponse;
import com.company.project.module.subscription.dto.response.AdminSettingsResponse;
import com.company.project.module.subscription.dto.response.AdminClanSubscriptionResponse;
import com.company.project.module.subscription.dto.response.AdminOrderDetailResponse;
import com.company.project.module.subscription.dto.response.AdminOrderResponse;
import com.company.project.module.subscription.dto.response.AdminPaymentEventResponse;
import java.time.LocalDateTime;

public interface SubscriptionAdminService {
    Long me();
    PageResponse<AdminPlanResponse> plans(int page, int size);
    AdminPlanResponse plan(Long id);
    AdminPlanResponse create(AdminPlanCommand request);
    AdminPlanResponse update(Long id, AdminPlanCommand request);
    AdminPreviewResponse previewPlan(Long id, AdminPlanCommand request);
    PageResponse<AdminRevisionResponse<AdminPlanTerms>> planRevisions(Long id, int page, int size);
    AdminSettingsResponse settings();
    AdminSettingsResponse updateSettings(AdminSettingsCommand request);
    AdminPreviewResponse previewSettings(AdminSettingsCommand request);
    PageResponse<AdminRevisionResponse<AdminSettingsTerms>> settingsRevisions(int page, int size);

    PageResponse<AdminOrderResponse> orders(int page, int size, String orderCode, Long clanId, Long buyerId,
            String state, LocalDateTime from, LocalDateTime to);

    AdminOrderDetailResponse order(Long id);

    PageResponse<AdminPaymentEventResponse> paymentEvents(int page, int size, String result, Long orderId,
            LocalDateTime from, LocalDateTime to);

    AdminClanSubscriptionResponse clanSubscription(Long clanId);
}
