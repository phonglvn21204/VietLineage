package com.company.project.module.website.service;

import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.website.dto.request.CreateWebsiteMediaUploadRequest;
import com.company.project.module.website.dto.response.WebsiteMediaAssetResponse;
import com.company.project.module.website.dto.response.WebsiteMediaUploadResponse;

public interface WebsiteMediaService {
    WebsiteMediaUploadResponse upload(Long userId, Long clanId, CreateWebsiteMediaUploadRequest request);

    WebsiteMediaAssetResponse finalizeUpload(Long userId, Long clanId, Long uploadId);

    PrivateMediaFileResponse ownerAssetDownload(Long userId, Long clanId, Long assetId, boolean inline);

    PrivateMediaFileResponse ownerPostMediaDownload(Long userId, Long clanId, Long postId, Long assetId, boolean inline);

    PrivateMediaFileResponse memberPostMediaDownload(Long userId, Long clanId, String postSlug, Long assetId, boolean inline);
}
