package com.company.project.module.website.dto.response;

import java.time.Instant;

public record PostContentResponse(String slug, String title, String content, String excerpt, Instant publishedAt) {
}
