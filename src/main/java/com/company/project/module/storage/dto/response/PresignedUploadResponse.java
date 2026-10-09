package com.company.project.module.storage.dto.response;

import lombok.*;

import java.time.Instant;
import java.util.Map;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PresignedUploadResponse {
    private String uploadUrl;
    private String publicUrl;
    private String objectKey;
    private String httpMethod;
    private Instant expiresAt;
    private Map<String, String> requiredHeaders;
}

