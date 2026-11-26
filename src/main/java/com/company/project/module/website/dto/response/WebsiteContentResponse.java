package com.company.project.module.website.dto.response;

import com.company.project.module.website.dto.request.ThemeConfiguration;

public record WebsiteContentResponse(String slug, String title, String description, String theme, ThemeConfiguration themeConfiguration) {
    public WebsiteContentResponse(String slug, String title, String description, String theme) {
        this(slug, title, description, theme, null);
    }
}
