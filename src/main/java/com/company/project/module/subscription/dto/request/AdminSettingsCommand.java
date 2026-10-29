package com.company.project.module.subscription.dto.request;

public record AdminSettingsCommand(long version, AdminSettingsTerms terms, boolean acknowledgeReduction,
        String reasonCode, String note, Long sourceRevisionId) {
}
