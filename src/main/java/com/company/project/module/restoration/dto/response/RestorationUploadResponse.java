package com.company.project.module.restoration.dto.response;
import com.company.project.module.restoration.enums.RestorationUploadStatus;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import java.time.Instant;
public record RestorationUploadResponse(Long uploadId, long version, RestorationUploadStatus status,
        Instant expiresAt, PrivateMediaFileResponse file) {
}
