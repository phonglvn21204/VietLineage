package com.company.project.module.website.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.website.dto.request.CreateAccessCodeRequest;
import com.company.project.module.website.dto.response.AccessCodeCreatedResponse;
import com.company.project.module.website.dto.response.AccessCodeResponse;
import com.company.project.module.website.dto.response.PostContentResponse;
import com.company.project.module.website.dto.response.PostSummaryResponse;
import com.company.project.module.website.dto.response.WebsiteContentResponse;
import com.company.project.module.website.dto.response.WebsiteGrantResponse;

public interface WebsiteSharingService {
    AccessCodeCreatedResponse create(Long userId, Long clanId, CreateAccessCodeRequest request);
    PageResponse<AccessCodeResponse> codes(Long userId, Long clanId, int page, int size);
    AccessCodeResponse revoke(Long userId, Long clanId, Long codeId, long version);
    WebsiteGrantResponse exchange(String slug, String code);
    WebsiteContentResponse site(String slug, String token);
    PageResponse<PostSummaryResponse> posts(String slug, String token, int page, int size);
    PostContentResponse post(String slug, String token, String postSlug);

    PrivateMediaFileResponse postMediaDownload(String slug, String token, String postSlug, Long assetId, boolean inline);
}
