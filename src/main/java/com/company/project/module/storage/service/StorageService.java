package com.company.project.module.storage.service;

import com.company.project.module.storage.dto.request.PresignedUploadRequest;
import com.company.project.module.storage.dto.response.PresignedUploadResponse;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;

public interface StorageService {

    /**
     * Generates a pre-signed PUT URL for uploading an image directly to Cloudflare R2 / AWS S3.
     *
     * @param userId  ID of the authenticated user requesting the upload
     * @param request metadata describing the upload (target type, file name, content type, size)
     * @return pre-signed upload response containing the upload URL and final public URL
     */
    PresignedUploadResponse generatePresignedUploadUrl(Long userId, PresignedUploadRequest request);

    PrivateMediaFileResponse privateMediaUpload(String key, String contentType, long size);

    String sealPrivateMedia(String sourceKey, String sealedKey, String contentType, long size);

    PrivateMediaFileResponse privateMediaDownload(String key);

    /** Signs a read of a media asset stored in the configured media bucket; returns null for external URLs. */
    PrivateMediaFileResponse mediaAssetDownload(String storedUrl, Long uploaderId);

    PrivateMediaFileResponse websiteMediaUpload(String key, String contentType, long size);

    String sealWebsiteMedia(String sourceKey, String sealedKey, String contentType, long size);

    PrivateMediaFileResponse websiteMediaDownload(String key, String contentType, boolean inline);
}

