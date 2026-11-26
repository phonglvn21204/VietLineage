package com.company.project.module.website.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.website.dto.request.CreateWebsiteThemeRequest;
import com.company.project.module.website.dto.request.UpdateWebsiteThemeRequest;
import com.company.project.module.website.dto.response.WebsiteThemeResponse;

public interface WebsiteThemeService {
    PageResponse<WebsiteThemeResponse> available(Long userId, int page, int size);
    PageResponse<WebsiteThemeResponse> list(int page, int size);
    WebsiteThemeResponse detail(Long id);
    WebsiteThemeResponse create(CreateWebsiteThemeRequest request);
    WebsiteThemeResponse update(Long id, UpdateWebsiteThemeRequest request);
}
