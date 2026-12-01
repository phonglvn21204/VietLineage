package com.company.project.module.website.service;

import com.company.project.module.website.dto.request.CreateWebsiteRequest;
import com.company.project.module.website.dto.request.UpdateWebsiteRequest;
import com.company.project.module.website.dto.request.WebsiteCommandRequest;
import com.company.project.module.website.dto.request.WebsiteSelectionRequest;
import com.company.project.module.website.dto.response.SlugSuggestionResponse;
import com.company.project.module.website.dto.response.WebsiteContentResponse;
import com.company.project.module.website.dto.response.WebsiteManagementResponse;
import com.company.project.module.website.dto.response.WebsiteSelectionResponse;

public interface WebsiteService {
    WebsiteManagementResponse create(Long userId, Long clanId, CreateWebsiteRequest request);
    WebsiteManagementResponse detail(Long userId, Long clanId);
    WebsiteManagementResponse update(Long userId, Long clanId, UpdateWebsiteRequest request);
    WebsiteManagementResponse publish(Long userId, Long clanId, WebsiteCommandRequest request);
    WebsiteManagementResponse unpublish(Long userId, Long clanId, WebsiteCommandRequest request);
    WebsiteContentResponse content(Long userId, Long clanId);
    SlugSuggestionResponse suggestSlug(Long userId, Long clanId, String desiredSlug);
    WebsiteSelectionResponse selection(Long userId, Long clanId);
    WebsiteSelectionResponse updateSelection(Long userId, Long clanId, WebsiteSelectionRequest request);
    WebsiteSelectionResponse contentSelection(Long userId, Long clanId);
}
