package com.company.project.module.website.dto.response;

import com.company.project.module.media.enums.MediaType;

public record WebsiteMediaAssetResponse(
        Long assetId,
        MediaType mediaType,
        String mimeType,
        long fileSize,
        String fileName) {
}
