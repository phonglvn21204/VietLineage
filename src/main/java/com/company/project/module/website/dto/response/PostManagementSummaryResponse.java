package com.company.project.module.website.dto.response;

import com.company.project.module.website.enums.PostStatus;
import java.time.Instant;

public record PostManagementSummaryResponse(Long id, String slug, String title, PostStatus status, long version, Instant publishedAt) {
}
