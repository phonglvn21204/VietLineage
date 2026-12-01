package com.company.project.module.website.dto.response;

import com.company.project.module.website.enums.PostStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

public record PostManagementResponse(
        Long id,
        Long websiteId,
        Long authorId,
        String slug,
        String title,
        String content,
        String excerpt,
        PostStatus status,
        long version,
        Instant publishedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long coverAssetId,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<PostBlockResponse> blocks) {
    public PostManagementResponse(Long id, Long websiteId, Long authorId, String slug, String title,
            String content, String excerpt, PostStatus status, long version, Instant publishedAt) {
        this(id, websiteId, authorId, slug, title, content, excerpt, status, version, publishedAt, null, null);
    }
}
