package com.company.project.module.website.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

public record PostContentResponse(
        String slug,
        String title,
        String content,
        String excerpt,
        Instant publishedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long coverAssetId,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<PostBlockResponse> blocks) {
    public PostContentResponse(String slug, String title, String content, String excerpt, Instant publishedAt) {
        this(slug, title, content, excerpt, publishedAt, null, null);
    }
}
