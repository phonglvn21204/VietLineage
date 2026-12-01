package com.company.project.module.website.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.website.dto.request.CreateWebsiteRequest;
import com.company.project.module.website.dto.request.UpdateWebsiteRequest;
import com.company.project.module.website.dto.request.WebsiteCommandRequest;
import com.company.project.module.website.dto.request.WebsiteSelectionRequest;
import com.company.project.module.website.dto.response.SlugSuggestionResponse;
import com.company.project.module.website.dto.response.WebsiteContentResponse;
import com.company.project.module.website.dto.response.WebsiteManagementResponse;
import com.company.project.module.website.dto.response.WebsiteSelectionResponse;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.service.WebsiteService;
import com.company.project.module.website.support.PostInput;
import com.company.project.module.website.support.WebsiteInput;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import java.util.Set;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/clans/{clanId}/website")
public class WebsiteController {
    private final WebsiteService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<WebsiteManagementResponse> create(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query, @RequestHeader(value = "Content-Type", required = false) String contentType,
            @RequestBody String body) {
        noQuery(query);
        WebsiteInput.jsonContentType(contentType);
        return ApiResponse.created(service.create(userId, clanId, CreateWebsiteRequest.parse(body)));
    }

    @GetMapping
    public ApiResponse<WebsiteManagementResponse> detail(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body) {
        noInput(query, body);
        return ApiResponse.success(service.detail(userId, clanId));
    }

    @PatchMapping
    public ApiResponse<WebsiteManagementResponse> update(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query, @RequestHeader(value = "Content-Type", required = false) String contentType,
            @RequestBody String body) {
        noQuery(query);
        WebsiteInput.jsonContentType(contentType);
        return ApiResponse.success(service.update(userId, clanId, UpdateWebsiteRequest.parse(body)));
    }

    @PostMapping("/publish")
    public ApiResponse<WebsiteManagementResponse> publish(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query, @RequestHeader(value = "Content-Type", required = false) String contentType,
            @RequestBody String body) {
        noQuery(query);
        WebsiteInput.jsonContentType(contentType);
        return ApiResponse.success(service.publish(userId, clanId, WebsiteCommandRequest.parse(body, true)));
    }

    @PostMapping("/unpublish")
    public ApiResponse<WebsiteManagementResponse> unpublish(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query, @RequestHeader(value = "Content-Type", required = false) String contentType,
            @RequestBody String body) {
        noQuery(query);
        WebsiteInput.jsonContentType(contentType);
        return ApiResponse.success(service.unpublish(userId, clanId, WebsiteCommandRequest.parse(body, false)));
    }

    @GetMapping("/content")
    public ApiResponse<WebsiteContentResponse> content(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body) {
        noInput(query, body);
        return ApiResponse.success(service.content(userId, clanId));
    }

    @GetMapping("/suggest-slug")
    public ApiResponse<SlugSuggestionResponse> suggestSlug(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body) {
        if (body != null) {
            throw WebsiteException.invalid();
        }
        PostInput.query(query, Set.of("desiredSlug"));
        String desiredSlug = query.getFirst("desiredSlug");
        return ApiResponse.success(service.suggestSlug(userId, clanId, desiredSlug));
    }

    @GetMapping("/selection")
    public ApiResponse<WebsiteSelectionResponse> selection(@AuthenticationPrincipal Long userId,
            @PathVariable Long clanId, @RequestParam MultiValueMap<String, String> query,
            @RequestBody(required = false) String body) {
        noInput(query, body);
        return ApiResponse.success(service.selection(userId, clanId));
    }

    @PutMapping("/selection")
    public ApiResponse<WebsiteSelectionResponse> updateSelection(@AuthenticationPrincipal Long userId,
            @PathVariable Long clanId, @RequestParam MultiValueMap<String, String> query,
            @RequestHeader(value = "Content-Type", required = false) String contentType, @RequestBody String body) {
        noQuery(query);
        WebsiteInput.jsonContentType(contentType);
        WebsiteSelectionRequest parsed;
        try {
            parsed = WebsiteSelectionRequest.parse(body);
        } catch (RuntimeException ex) {
            log.warn("Rejected website selection payload: clanId={} queryKeys={} bodyLength={}",
                    clanId, query.keySet(), body == null ? -1 : body.length());
            throw ex;
        }
        return ApiResponse.success(service.updateSelection(userId, clanId, parsed));
    }

    @GetMapping("/content/selection")
    public ApiResponse<WebsiteSelectionResponse> contentSelection(@AuthenticationPrincipal Long userId,
            @PathVariable Long clanId, @RequestParam MultiValueMap<String, String> query,
            @RequestBody(required = false) String body) {
        noInput(query, body);
        return ApiResponse.success(service.contentSelection(userId, clanId));
    }

    private void noInput(MultiValueMap<String, String> query, String body) {
        noQuery(query);
        if (body != null) {
            throw WebsiteException.invalid();
        }
    }

    private void noQuery(MultiValueMap<String, String> query) {
        if (!query.isEmpty()) {
            throw WebsiteException.invalid();
        }
    }
}
