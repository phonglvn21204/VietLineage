package com.company.project.module.event.dto.response;

import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;

public record EventMediaUploadResponse(Long uploadId, long eventVersion, PrivateMediaFileResponse file) {
}
