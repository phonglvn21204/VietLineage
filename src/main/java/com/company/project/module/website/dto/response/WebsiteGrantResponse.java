package com.company.project.module.website.dto.response;

import java.time.Instant;

public record WebsiteGrantResponse(String accessToken, Instant expiresAt) {
    @Override
    public String toString() {
        return "WebsiteGrantResponse[REDACTED]";
    }
}
