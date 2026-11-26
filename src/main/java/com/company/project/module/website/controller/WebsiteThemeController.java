package com.company.project.module.website.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.website.dto.response.WebsiteThemeResponse;
import com.company.project.module.website.service.WebsiteThemeService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/website-themes")
public class WebsiteThemeController {
    private final WebsiteThemeService service;

    @GetMapping
    public ApiResponse<PageResponse<WebsiteThemeResponse>> available(@AuthenticationPrincipal Long userId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(service.available(userId, page, size));
    }
}
