package com.company.project.module.website.dto.response;

import com.company.project.module.website.dto.request.ThemeConfiguration;

public record WebsiteThemeResponse(Long id, String code, String name, String description, String previewImageUrl,
        boolean active, long version, ThemeConfiguration configuration) {
}
