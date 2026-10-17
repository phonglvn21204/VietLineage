package com.company.project.module.website.dto.response;

import com.company.project.module.website.enums.PostStatus;
import java.time.Instant;

public record PostManagementResponse(Long id, Long websiteId, Long authorId, String slug, String title,
        String content, String excerpt, PostStatus status, long version, Instant publishedAt) {
}
