package com.company.project.module.website.dto.response;

import java.time.Instant;

public record PostSummaryResponse(String slug, String title, String excerpt, Instant publishedAt) {
}
