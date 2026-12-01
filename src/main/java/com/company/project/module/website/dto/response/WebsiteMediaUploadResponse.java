package com.company.project.module.website.dto.response;

import com.company.project.module.media.enums.MediaType;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;

public record WebsiteMediaUploadResponse(
        Long uploadId,
        String fileName,
        String contentType,
        long fileSize,
        MediaType mediaType,
        PrivateMediaFileResponse upload) {
}
