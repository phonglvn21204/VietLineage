package com.company.project.module.storage.dto.response;

import java.time.Instant;
import java.util.Map;

public record PrivateMediaFileResponse(String url, String httpMethod, Instant expiresAt,
        Map<String, String> requiredHeaders) {
}
