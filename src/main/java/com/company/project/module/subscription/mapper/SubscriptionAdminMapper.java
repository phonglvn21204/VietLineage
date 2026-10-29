package com.company.project.module.subscription.mapper;

import com.company.project.module.subscription.dto.request.AdminPlanTerms;
import com.company.project.module.subscription.dto.request.AdminSettingsTerms;
import com.company.project.module.subscription.dto.response.AdminRevisionResponse;
import com.company.project.module.subscription.entity.SubscriptionPlanRevision;
import com.company.project.module.subscription.entity.SubscriptionSettings;
import com.company.project.module.subscription.entity.SubscriptionSettingsRevision;

public final class SubscriptionAdminMapper {
    private SubscriptionAdminMapper() {
    }

    public static AdminSettingsTerms terms(SubscriptionSettings s) {
        return new AdminSettingsTerms(s.getFreeMaxTrees(), s.getFreeMaxMembers(), s.isNewOrdersEnabled(),
                s.isRenewalsEnabled(), s.getCheckoutTtlMinutes(), s.isRetroRequestsEnabled());
    }

    public static AdminPlanTerms terms(SubscriptionPlanRevision r) {
        return new AdminPlanTerms(r.getName(), r.getDescription(), r.getPrice(), r.getCurrency(),
                r.getDurationDays(), r.getMaxTrees(), r.getMaxMembers(), r.getMaxRetroRestorations(), r.isSaleEnabled());
    }

    public static void apply(SubscriptionSettings s, AdminSettingsTerms t) {
        s.setFreeMaxTrees(t.freeMaxTrees());
        s.setFreeMaxMembers(t.freeMaxMembers());
        s.setNewOrdersEnabled(t.newOrdersEnabled());
        s.setRenewalsEnabled(t.renewalsEnabled());
        s.setCheckoutTtlMinutes(t.checkoutTtlMinutes());
        s.setRetroRequestsEnabled(t.retroRequestsEnabled());
    }

    public static AdminRevisionResponse<AdminPlanTerms> revision(SubscriptionPlanRevision r) {
        return new AdminRevisionResponse<>(r.getId(), r.getVersion(), r.getActorId(), r.getRecordedAt(),
                r.getReasonCode(), r.getNote(), r.getSourceRevisionId(), terms(r));
    }

    public static AdminRevisionResponse<AdminSettingsTerms> revision(SubscriptionSettingsRevision r) {
        return new AdminRevisionResponse<>(r.getId(), r.getVersion(), r.getActorId(), r.getRecordedAt(),
                r.getReasonCode(), r.getNote(), r.getSourceRevisionId(),
                new AdminSettingsTerms(r.getFreeMaxTrees(), r.getFreeMaxMembers(), r.isNewOrdersEnabled(),
                        r.isRenewalsEnabled(), r.getCheckoutTtlMinutes(), r.isRetroRequestsEnabled()));
    }
}
