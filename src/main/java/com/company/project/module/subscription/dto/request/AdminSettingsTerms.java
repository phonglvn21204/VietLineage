package com.company.project.module.subscription.dto.request;

public record AdminSettingsTerms(int freeMaxTrees, int freeMaxMembers, boolean newOrdersEnabled,
        boolean renewalsEnabled, int checkoutTtlMinutes, boolean retroRequestsEnabled) {
}
