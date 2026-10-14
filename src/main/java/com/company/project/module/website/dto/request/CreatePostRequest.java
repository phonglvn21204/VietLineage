package com.company.project.module.website.dto.request;

import com.company.project.module.website.support.PostInput;
import com.company.project.module.website.support.WebsiteInput;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;

public record CreatePostRequest(String slug, String title, String content, String excerpt) {
    public CreatePostRequest {
        slug = WebsiteInput.slug(slug, 100);
        title = WebsiteInput.text(title, 255);
        content = WebsiteInput.text(content, 50000);
        excerpt = PostInput.excerpt(excerpt);
    }

    public static CreatePostRequest parse(String raw) {
        JsonNode body = WebsiteInput.parse(raw, Set.of("slug", "title", "content", "excerpt"), PostInput.MAX_JSON_LENGTH);
        return new CreatePostRequest(body.path("slug").isTextual() ? body.path("slug").textValue() : null, WebsiteInput.text(body, "title", 255),
                WebsiteInput.text(body, "content", 50000), PostInput.excerpt(body));
    }
}
