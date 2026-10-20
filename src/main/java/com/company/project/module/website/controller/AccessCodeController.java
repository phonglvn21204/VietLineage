package com.company.project.module.website.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.website.dto.request.CreateAccessCodeRequest;
import com.company.project.module.website.dto.request.WebsiteCommandRequest;
import com.company.project.module.website.dto.response.AccessCodeCreatedResponse;
import com.company.project.module.website.dto.response.AccessCodeResponse;
import com.company.project.module.website.service.WebsiteSharingService;
import com.company.project.module.website.support.PostInput;
import com.company.project.module.website.support.WebsiteInput;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import java.util.Set;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/clans/{clanId}/website/access-codes")
public class AccessCodeController {
    private final WebsiteSharingService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AccessCodeCreatedResponse> create(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query, @RequestHeader(value = "Content-Type", required = false) String type,
            @RequestBody String body) {
        PostInput.query(query, Set.of());
        WebsiteInput.jsonContentType(type);
        return ApiResponse.created(service.create(userId, clanId, CreateAccessCodeRequest.parse(body)));
    }

    @GetMapping
    public ApiResponse<PageResponse<AccessCodeResponse>> list(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body) {
        PostInput.noBody(body);
        PostInput.query(query, Set.of("page", "size"));
        return ApiResponse.success(service.codes(userId, clanId, PostInput.page(query, "page", 0), PostInput.page(query, "size", 20)));
    }

    @PostMapping("/{codeId}/revoke")
    public ApiResponse<AccessCodeResponse> revoke(@AuthenticationPrincipal Long userId, @PathVariable Long clanId, @PathVariable Long codeId,
            @RequestParam MultiValueMap<String, String> query, @RequestHeader(value = "Content-Type", required = false) String type,
            @RequestBody String body) {
        PostInput.query(query, Set.of());
        WebsiteInput.jsonContentType(type);
        return ApiResponse.success(service.revoke(userId, clanId, codeId, WebsiteCommandRequest.parse(body, false).version()));
    }
}
