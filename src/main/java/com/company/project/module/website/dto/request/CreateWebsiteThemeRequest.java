package com.company.project.module.website.dto.request;

import com.company.project.module.website.validator.WebsiteThemeInput;
import com.company.project.module.website.support.WebsiteInput;

public record CreateWebsiteThemeRequest(String code, String name, String description, String previewImageUrl,
        boolean active, ThemeConfiguration configuration) {
    public CreateWebsiteThemeRequest {
        code = WebsiteThemeInput.code(code);
        name = WebsiteInput.text(name, 120);
        description = WebsiteInput.text(description, 1000);
        WebsiteThemeInput.imageUrl(previewImageUrl);
        WebsiteThemeInput.requiredConfiguration(configuration);
    }
}
