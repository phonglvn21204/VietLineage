package com.company.project.module.website.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.website.dto.request.CreatePostRequest;
import com.company.project.module.website.dto.request.UpdatePostRequest;
import com.company.project.module.website.dto.request.WebsiteCommandRequest;
import com.company.project.module.website.dto.response.PostContentResponse;
import com.company.project.module.website.dto.response.PostManagementResponse;
import com.company.project.module.website.dto.response.PostManagementSummaryResponse;
import com.company.project.module.website.dto.response.PostSummaryResponse;
import com.company.project.module.website.service.PostService;
import com.company.project.module.website.support.PostInput;
import com.company.project.module.website.support.WebsiteInput;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
@RequestMapping("/api/v1/clans/{clanId}/website")
public class PostController {
    private final PostService service;

    @PostMapping("/posts")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PostManagementResponse> create(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query, @RequestHeader(value = "Content-Type", required = false) String type,
            @RequestBody String body) {
        writing(query, type);
        return ApiResponse.created(service.create(userId, clanId, CreatePostRequest.parse(body)));
    }

    @GetMapping("/posts")
    public ApiResponse<PageResponse<PostManagementSummaryResponse>> list(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body) {
        PostInput.noBody(body);
        PostInput.query(query, Set.of("page", "size", "status"));
        return ApiResponse.success(service.list(userId, clanId, PostInput.page(query, "page", 0), PostInput.page(query, "size", 20),
                PostInput.status(query.getFirst("status"))));
    }

    @GetMapping("/posts/{postId}")
    public ApiResponse<PostManagementResponse> detail(@AuthenticationPrincipal Long userId, @PathVariable Long clanId, @PathVariable Long postId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body) {
        reading(query, body);
        return ApiResponse.success(service.detail(userId, clanId, postId));
    }

    @PatchMapping("/posts/{postId}")
    public ApiResponse<PostManagementResponse> update(@AuthenticationPrincipal Long userId, @PathVariable Long clanId, @PathVariable Long postId,
            @RequestParam MultiValueMap<String, String> query, @RequestHeader(value = "Content-Type", required = false) String type,
            @RequestBody String body) {
        writing(query, type);
        return ApiResponse.success(service.update(userId, clanId, postId, UpdatePostRequest.parse(body)));
    }

    @PostMapping("/posts/{postId}/publish")
    public ApiResponse<PostManagementResponse> publish(@AuthenticationPrincipal Long userId, @PathVariable Long clanId, @PathVariable Long postId,
            @RequestParam MultiValueMap<String, String> query, @RequestHeader(value = "Content-Type", required = false) String type,
            @RequestBody String body) {
        writing(query, type);
        return ApiResponse.success(service.publish(userId, clanId, postId, WebsiteCommandRequest.parse(body, true)));
    }

    @PostMapping("/posts/{postId}/hide")
    public ApiResponse<PostManagementResponse> hide(@AuthenticationPrincipal Long userId, @PathVariable Long clanId, @PathVariable Long postId,
            @RequestParam MultiValueMap<String, String> query, @RequestHeader(value = "Content-Type", required = false) String type,
            @RequestBody String body) {
        writing(query, type);
        return ApiResponse.success(service.hide(userId, clanId, postId, WebsiteCommandRequest.parse(body, false)));
    }

    @DeleteMapping("/posts/{postId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Long userId, @PathVariable Long clanId, @PathVariable Long postId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body) {
        PostInput.noBody(body);
        PostInput.query(query, Set.of("version"));
        service.delete(userId, clanId, postId, PostInput.number(query.getFirst("version")));
    }

    @GetMapping("/content/posts")
    public ApiResponse<PageResponse<PostSummaryResponse>> contentList(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body) {
        PostInput.noBody(body);
        PostInput.query(query, Set.of("page", "size"));
        return ApiResponse.success(service.contentList(userId, clanId, PostInput.page(query, "page", 0), PostInput.page(query, "size", 20)));
    }

    @GetMapping("/content/posts/{postSlug}")
    public ApiResponse<PostContentResponse> content(@AuthenticationPrincipal Long userId, @PathVariable Long clanId, @PathVariable String postSlug,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body) {
        reading(query, body);
        return ApiResponse.success(service.content(userId, clanId, postSlug));
    }

    private void writing(MultiValueMap<String, String> query, String type) {
        PostInput.query(query, Set.of());
        WebsiteInput.jsonContentType(type);
    }

    private void reading(MultiValueMap<String, String> query, String body) {
        PostInput.query(query, Set.of());
        PostInput.noBody(body);
    }
}
