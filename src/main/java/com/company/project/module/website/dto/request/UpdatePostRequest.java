package com.company.project.module.website.dto.request;

import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.support.PostInput;
import com.company.project.module.website.support.WebsiteInput;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Set;

public record UpdatePostRequest(
        long version,
        String title,
        String content,
        boolean excerptProvided,
        String excerpt,
        boolean coverAssetIdProvided,
        Long coverAssetId,
        boolean blocksProvided,
        List<PostBlockInput> blocks) {
    public UpdatePostRequest(long version, String title, String content, boolean excerptProvided, String excerpt) {
        this(version, title, content, excerptProvided, excerpt, false, null, false, null);
    }

    public UpdatePostRequest {
        if (version < 0 || title == null && content == null && !excerptProvided
                && !coverAssetIdProvided && !blocksProvided) {
            throw WebsiteException.invalid();
        }
        title = title == null ? null : WebsiteInput.text(title, 255);
        content = content == null ? null : WebsiteInput.text(content, 50000);
        excerpt = PostInput.excerpt(excerpt);
        if (!excerptProvided && excerpt != null) {
            throw WebsiteException.invalid();
        }
        if (coverAssetIdProvided && coverAssetId != null && coverAssetId <= 0) {
            throw WebsiteException.invalid();
        }
        if (!coverAssetIdProvided && coverAssetId != null) {
            throw WebsiteException.invalid();
        }
        if (blocksProvided && blocks != null) {
            if (blocks.isEmpty() || blocks.size() > PostInput.MAX_BLOCKS) {
                throw WebsiteException.invalid();
            }
            blocks = List.copyOf(blocks);
        }
        if (!blocksProvided && blocks != null) {
            throw WebsiteException.invalid();
        }
    }

    public static UpdatePostRequest parse(String raw) {
        JsonNode body = WebsiteInput.parse(
                raw,
                Set.of("version", "title", "content", "excerpt", "coverAssetId", "blocks"),
                PostInput.MAX_JSON_LENGTH);
        return new UpdatePostRequest(
                WebsiteInput.version(body),
                body.has("title") ? WebsiteInput.text(body, "title", 255) : null,
                body.has("content") ? WebsiteInput.text(body, "content", 50000) : null,
                body.has("excerpt"),
                PostInput.excerpt(body),
                body.has("coverAssetId"),
                PostInput.coverAssetId(body),
                body.has("blocks"),
                PostInput.blocks(body));
    }
}
