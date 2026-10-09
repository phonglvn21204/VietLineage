package com.company.project.module.familytree.dto.response;

import java.time.Instant;
import java.util.Map;

public record EvidenceFileResponse(
        String url,
        String httpMethod,
        Instant expiresAt,
        Map<String, String> requiredHeaders,
        Long evidenceVersion) {}
