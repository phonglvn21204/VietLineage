package com.company.project.module.website.dto.request;

import com.company.project.module.website.validator.WebsiteThemeInput;

public record ThemeConfiguration(String layout, String font, String primaryColor, String backgroundColor,
        String textColor, String accentColor, String backgroundImageUrl) {
    public ThemeConfiguration {
        WebsiteThemeInput.layout(layout);
        WebsiteThemeInput.font(font);
        WebsiteThemeInput.color(primaryColor);
        WebsiteThemeInput.color(backgroundColor);
        WebsiteThemeInput.color(textColor);
        WebsiteThemeInput.color(accentColor);
        WebsiteThemeInput.imageUrl(backgroundImageUrl);
    }
}
