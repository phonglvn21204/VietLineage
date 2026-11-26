package com.company.project.module.website.dto.request;

import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.support.WebsiteInput;
import com.company.project.module.website.validator.WebsiteThemeInput;

public record UpdateWebsiteThemeRequest(long version, String name, String description, boolean previewImageProvided,
        String previewImageUrl, Boolean active, ThemeConfiguration configuration) {
    public UpdateWebsiteThemeRequest {
        if (version < 0 || name == null && description == null && !previewImageProvided && active == null && configuration == null) {
            throw WebsiteException.invalid();
        }
        if (name != null) {
            name = WebsiteInput.text(name, 120);
        }
        if (description != null) {
            description = WebsiteInput.text(description, 1000);
        }
        WebsiteThemeInput.imageUrl(previewImageUrl);
    }
}
