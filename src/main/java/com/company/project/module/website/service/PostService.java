package com.company.project.module.website.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.website.dto.request.CreatePostRequest;
import com.company.project.module.website.dto.request.UpdatePostRequest;
import com.company.project.module.website.dto.request.WebsiteCommandRequest;
import com.company.project.module.website.dto.response.PostContentResponse;
import com.company.project.module.website.dto.response.PostManagementResponse;
import com.company.project.module.website.dto.response.PostManagementSummaryResponse;
import com.company.project.module.website.dto.response.PostSummaryResponse;
import com.company.project.module.website.enums.PostStatus;

public interface PostService {
    PostManagementResponse create(Long userId, Long clanId, CreatePostRequest request);
    PageResponse<PostManagementSummaryResponse> list(Long userId, Long clanId, int page, int size, PostStatus status);
    PostManagementResponse detail(Long userId, Long clanId, Long id);
    PostManagementResponse update(Long userId, Long clanId, Long id, UpdatePostRequest request);
    PostManagementResponse publish(Long userId, Long clanId, Long id, WebsiteCommandRequest request);
    PostManagementResponse hide(Long userId, Long clanId, Long id, WebsiteCommandRequest request);
    void delete(Long userId, Long clanId, Long id, long version);
    PageResponse<PostSummaryResponse> contentList(Long userId, Long clanId, int page, int size);
    PostContentResponse content(Long userId, Long clanId, String slug);
}
