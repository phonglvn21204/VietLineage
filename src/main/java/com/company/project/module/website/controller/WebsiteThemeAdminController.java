package com.company.project.module.website.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.website.dto.response.WebsiteThemeResponse;
import com.company.project.module.website.service.WebsiteThemeService;
import com.company.project.module.website.support.WebsiteInput;
import com.company.project.module.website.validator.WebsiteThemeInput;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/website-themes")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
public class WebsiteThemeAdminController {
    private final WebsiteThemeService service;

    @GetMapping
    public ApiResponse<PageResponse<WebsiteThemeResponse>> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(service.list(page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<WebsiteThemeResponse> detail(@PathVariable Long id) {
        return ApiResponse.success(service.detail(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<WebsiteThemeResponse> create(@RequestHeader(value = "Content-Type", required = false) String type,
            @RequestBody String body) {
        WebsiteInput.jsonContentType(type);
        return ApiResponse.created(service.create(WebsiteThemeInput.create(body)));
    }

    @PatchMapping("/{id}")
    public ApiResponse<WebsiteThemeResponse> update(@PathVariable Long id,
            @RequestHeader(value = "Content-Type", required = false) String type, @RequestBody String body) {
        WebsiteInput.jsonContentType(type);
        return ApiResponse.success(service.update(id, WebsiteThemeInput.update(body)));
    }
}
