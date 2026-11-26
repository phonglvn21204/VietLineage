package com.company.project.module.website.dto.request;

import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.support.WebsiteInput;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;
import com.company.project.module.website.validator.WebsiteThemeInput;

public record UpdateWebsiteRequest(long version, String title, String description, String theme, WebsiteVisibility visibility) {
    public UpdateWebsiteRequest {
        if (version < 0 || title == null && description == null && theme == null && visibility == null) {
            throw WebsiteException.invalid();
        }
        if (title != null) {
            title = WebsiteInput.text(title, 255);
        }
        if (description != null) {
            description = WebsiteInput.text(description, 5000);
        }
        if (theme != null) {
            theme = WebsiteThemeInput.code(theme);
        }
    }

    public static UpdateWebsiteRequest parse(String raw) {
        JsonNode body = WebsiteInput.parse(raw, Set.of("version", "title", "description", "theme", "visibility"));
        WebsiteVisibility visibility = null;
        if (body.has("visibility")) {
            try {
                visibility = WebsiteVisibility.valueOf(WebsiteInput.text(body, "visibility", 16));
            } catch (IllegalArgumentException ex) {
                throw WebsiteException.invalid();
            }
        }
        return new UpdateWebsiteRequest(WebsiteInput.version(body),
                body.has("title") ? WebsiteInput.text(body, "title", 255) : null,
                body.has("description") ? WebsiteInput.text(body, "description", 5000) : null, body.has("theme") ? WebsiteInput.text(body, "theme", 64) : null, visibility);
    }
}
