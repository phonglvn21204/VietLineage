package com.company.project.module.website.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.website.dto.response.PostContentResponse;
import com.company.project.module.website.dto.response.PostSummaryResponse;
import com.company.project.module.website.dto.response.WebsiteContentResponse;
import com.company.project.module.website.dto.response.WebsiteGrantResponse;
import com.company.project.module.website.dto.response.GuestWebsiteResources;
import com.company.project.module.familytree.dto.response.FamilyGraphResponse;
import com.company.project.module.website.service.WebsiteGuestResourcesService;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.service.WebsiteSharingService;
import com.company.project.module.website.support.PostInput;
import com.company.project.module.website.support.WebsiteAccessLimiter;
import com.company.project.module.website.support.WebsiteInput;
import com.company.project.module.website.support.WebsiteSecrets;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.Collections;
import java.util.List;
import java.util.Set;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/public/clan-websites/{websiteSlug}")
public class GuestWebsiteController {
    private final WebsiteSharingService service;
    private final WebsiteGuestResourcesService resources;
    private final WebsiteAccessLimiter limiter;

    @GetMapping("/trees")
    public ApiResponse<List<GuestWebsiteResources.Tree>> trees(@PathVariable String websiteSlug,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body,
            HttpServletRequest request) {
        input(query, body, Set.of());
        limiter.consume(request.getRemoteAddr());
        return ApiResponse.success(resources.trees(websiteSlug, token(request)));
    }

    @GetMapping("/trees/{treeId}/graph")
    public ApiResponse<FamilyGraphResponse> treeGraph(@PathVariable String websiteSlug, @PathVariable Long treeId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body,
            HttpServletRequest request) {
        input(query, body, Set.of());
        limiter.consume(request.getRemoteAddr());
        return ApiResponse.success(resources.treeGraph(websiteSlug, token(request), treeId));
    }

    @GetMapping("/trees/{treeId}/members/{memberId}")
    public ApiResponse<GuestWebsiteResources.Member> treeMember(@PathVariable String websiteSlug,
            @PathVariable Long treeId, @PathVariable Long memberId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body,
            HttpServletRequest request) {
        input(query, body, Set.of());
        limiter.consume(request.getRemoteAddr());
        return ApiResponse.success(resources.treeMember(websiteSlug, token(request), treeId, memberId));
    }

    @GetMapping("/events")
    public ApiResponse<List<GuestWebsiteResources.Event>> events(@PathVariable String websiteSlug,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body,
            HttpServletRequest request) {
        input(query, body, Set.of());
        limiter.consume(request.getRemoteAddr());
        return ApiResponse.success(resources.events(websiteSlug, token(request)));
    }

    @GetMapping("/albums")
    public ApiResponse<List<GuestWebsiteResources.Album>> albums(@PathVariable String websiteSlug,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body,
            HttpServletRequest request) {
        input(query, body, Set.of());
        limiter.consume(request.getRemoteAddr());
        return ApiResponse.success(resources.albums(websiteSlug, token(request)));
    }

    @GetMapping("/albums/{albumId}")
    public ApiResponse<GuestWebsiteResources.AlbumDetail> album(@PathVariable String websiteSlug,
            @PathVariable Long albumId, @RequestParam MultiValueMap<String, String> query,
            @RequestBody(required = false) String body, HttpServletRequest request) {
        input(query, body, Set.of("page"));
        limiter.consume(request.getRemoteAddr());
        return ApiResponse.success(resources.album(websiteSlug, token(request), albumId,
                PostInput.page(query, "page", 0)));
    }

    @GetMapping
    public ApiResponse<WebsiteContentResponse> site(@PathVariable String websiteSlug, @RequestParam MultiValueMap<String, String> query,
            @RequestBody(required = false) String body, HttpServletRequest request) {
        input(query, body, Set.of());
        limiter.consume(request.getRemoteAddr());
        return ApiResponse.success(service.site(websiteSlug, token(request)));
    }

    @GetMapping("/posts")
    public ApiResponse<PageResponse<PostSummaryResponse>> posts(@PathVariable String websiteSlug,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body, HttpServletRequest request) {
        input(query, body, Set.of("page", "size"));
        limiter.consume(request.getRemoteAddr());
        return ApiResponse.success(service.posts(websiteSlug, token(request), PostInput.page(query, "page", 0), PostInput.page(query, "size", 20)));
    }

    @GetMapping("/posts/{postSlug}")
    public ApiResponse<PostContentResponse> post(@PathVariable String websiteSlug, @PathVariable String postSlug,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body, HttpServletRequest request) {
        input(query, body, Set.of());
        limiter.consume(request.getRemoteAddr());
        return ApiResponse.success(service.post(websiteSlug, token(request), postSlug));
    }

    @GetMapping("/posts/{postSlug}/media/{assetId}/download")
    public ApiResponse<PrivateMediaFileResponse> postMediaDownload(@PathVariable String websiteSlug,
            @PathVariable String postSlug, @PathVariable Long assetId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body, HttpServletRequest request) {
        input(query, body, Set.of("disposition"));
        limiter.consume(request.getRemoteAddr());
        return ApiResponse.success(service.postMediaDownload(
                websiteSlug, token(request), postSlug, assetId, PostInput.inlineDisposition(query.getFirst("disposition"))));
    }

    @PostMapping("/access")
    public ApiResponse<WebsiteGrantResponse> exchange(@PathVariable String websiteSlug, @RequestParam MultiValueMap<String, String> query,
            @RequestHeader(value = "Content-Type", required = false) String type, @RequestBody String body, HttpServletRequest request) {
        PostInput.query(query, Set.of());
        WebsiteInput.jsonContentType(type);
        JsonNode value = WebsiteInput.parse(body, Set.of("code"), 1024).get("code");
        if (value == null || !value.isTextual()) {
            throw WebsiteException.invalid();
        }
        String code = value.textValue();
        WebsiteSecrets.digest(code);
        limiter.consume(request.getRemoteAddr());
        return ApiResponse.success(service.exchange(websiteSlug, code));
    }

    private void input(MultiValueMap<String, String> query, String body, Set<String> allowed) {
        PostInput.query(query, allowed);
        PostInput.noBody(body);
    }

    private String token(HttpServletRequest request) {
        List<String> headers = Collections.list(request.getHeaders("X-Website-Access-Token"));
        if (headers.size() > 1) {
            throw WebsiteException.invalid();
        }
        return headers.isEmpty() ? null : headers.get(0);
    }
}
