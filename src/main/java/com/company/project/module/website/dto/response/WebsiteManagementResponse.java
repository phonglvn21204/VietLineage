package com.company.project.module.website.dto.response;

import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.dto.request.ThemeConfiguration;

public record WebsiteManagementResponse(Long id, Long clanId, String slug, String title, String description,
        String theme, WebsiteVisibility visibility, Boolean isPublished, long version, ThemeConfiguration themeConfiguration) {
}
