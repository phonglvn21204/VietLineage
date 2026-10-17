package com.company.project.module.website.dto.request;

import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.support.PostInput;
import com.company.project.module.website.support.WebsiteInput;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;

public record UpdatePostRequest(long version, String title, String content, boolean excerptProvided, String excerpt) {
    public UpdatePostRequest {
        if (version < 0 || title == null && content == null && !excerptProvided) {
            throw WebsiteException.invalid();
        }
        title = title == null ? null : WebsiteInput.text(title, 255);
        content = content == null ? null : WebsiteInput.text(content, 50000);
        excerpt = PostInput.excerpt(excerpt);
        if (!excerptProvided && excerpt != null) {
            throw WebsiteException.invalid();
        }
    }

    public static UpdatePostRequest parse(String raw) {
        JsonNode body = WebsiteInput.parse(raw, Set.of("version", "title", "content", "excerpt"), PostInput.MAX_JSON_LENGTH);
        return new UpdatePostRequest(WebsiteInput.version(body), body.has("title") ? WebsiteInput.text(body, "title", 255) : null,
                body.has("content") ? WebsiteInput.text(body, "content", 50000) : null,
                body.has("excerpt"), PostInput.excerpt(body));
    }
}
