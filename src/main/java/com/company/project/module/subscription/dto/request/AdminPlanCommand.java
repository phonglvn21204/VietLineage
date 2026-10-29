package com.company.project.module.subscription.dto.request;

public record AdminPlanCommand(String code, Long version, AdminPlanTerms terms,
        String reasonCode, String note, Long sourceRevisionId) {
}
