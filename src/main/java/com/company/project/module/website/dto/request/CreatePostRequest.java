package com.company.project.module.website.dto.request;

import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.support.PostInput;
import com.company.project.module.website.support.WebsiteInput;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Set;

public record CreatePostRequest(
        String slug,
        String title,
        String content,
        String excerpt,
        Long coverAssetId,
        List<PostBlockInput> blocks) {
    public CreatePostRequest(String slug, String title, String content, String excerpt) {
        this(slug, title, content, excerpt, null, null);
    }

    public CreatePostRequest {
        slug = WebsiteInput.slug(slug, 100);
        title = WebsiteInput.text(title, 255);
        excerpt = PostInput.excerpt(excerpt);
        if (coverAssetId != null && coverAssetId <= 0) {
            throw WebsiteException.invalid();
        }
        if (blocks != null) {
            if (blocks.isEmpty() || blocks.size() > PostInput.MAX_BLOCKS) {
                throw WebsiteException.invalid();
            }
            blocks = List.copyOf(blocks);
        }
        content = PostInput.deriveContent(title, content, blocks);
    }

    public static CreatePostRequest parse(String raw) {
        JsonNode body = WebsiteInput.parse(
                raw,
                Set.of("slug", "title", "content", "excerpt", "coverAssetId", "blocks"),
                PostInput.MAX_JSON_LENGTH);
        String slug = body.path("slug").isTextual() ? body.path("slug").textValue() : null;
        String title = WebsiteInput.text(body, "title", 255);
        String content = body.has("content") && !body.get("content").isNull()
                ? WebsiteInput.text(body, "content", 50000)
                : null;
        String excerpt = PostInput.excerpt(body);
        Long coverAssetId = PostInput.coverAssetId(body);
        List<PostBlockInput> blocks = PostInput.blocks(body);
        return new CreatePostRequest(slug, title, content, excerpt, coverAssetId, blocks);
    }
}
