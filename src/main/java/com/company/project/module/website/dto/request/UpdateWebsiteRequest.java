package com.company.project.module.website.dto.request;

import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.support.WebsiteInput;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;

public record UpdateWebsiteRequest(long version, String title, String description, boolean themeProvided) {
    public UpdateWebsiteRequest {
        if (version < 0 || title == null && description == null && !themeProvided) {
            throw WebsiteException.invalid();
        }
        if (title != null) {
            title = WebsiteInput.text(title, 255);
        }
        if (description != null) {
            description = WebsiteInput.text(description, 5000);
        }
    }

    public static UpdateWebsiteRequest parse(String raw) {
        JsonNode body = WebsiteInput.parse(raw, Set.of("version", "title", "description", "theme", "visibility"));
        WebsiteInput.defaults(body);
        if (!body.has("title") && !body.has("description") && !body.has("theme")) {
            throw WebsiteException.invalid();
        }
        return new UpdateWebsiteRequest(WebsiteInput.version(body),
                body.has("title") ? WebsiteInput.text(body, "title", 255) : null,
                body.has("description") ? WebsiteInput.text(body, "description", 5000) : null, body.has("theme"));
    }
}
