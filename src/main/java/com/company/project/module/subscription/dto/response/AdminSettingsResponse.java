package com.company.project.module.subscription.dto.response;

import com.company.project.module.subscription.dto.request.AdminSettingsTerms;

public record AdminSettingsResponse(long version, AdminSettingsTerms terms) {
}
