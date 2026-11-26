package com.company.project.module.website.dto.request;

import com.company.project.module.website.support.WebsiteInput;
import com.company.project.module.website.exception.WebsiteException;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;
import com.company.project.module.website.validator.WebsiteThemeInput;

public record CreateWebsiteRequest(String slug, String title, String description, String theme) {
    public CreateWebsiteRequest(String slug, String title, String description) {
        this(slug, title, description, "DEFAULT");
    }

    public CreateWebsiteRequest {
        slug = WebsiteInput.slug(slug);
        title = WebsiteInput.text(title, 255);
        description = WebsiteInput.text(description, 5000);
        theme = WebsiteThemeInput.code(theme);
    }

    public static CreateWebsiteRequest parse(String raw) {
        JsonNode body = WebsiteInput.parse(raw, Set.of("slug", "title", "description", "theme", "visibility"));
        WebsiteInput.defaults(body);
        if (!body.path("slug").isTextual()) {
            throw WebsiteException.invalid();
        }
        return new CreateWebsiteRequest(body.path("slug").textValue(), WebsiteInput.text(body, "title", 255),
                WebsiteInput.text(body, "description", 5000), body.has("theme") ? WebsiteInput.text(body, "theme", 64) : "DEFAULT");
    }
}
