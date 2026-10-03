package com.company.project.module.storage.dto.response;

import java.time.Instant;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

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

