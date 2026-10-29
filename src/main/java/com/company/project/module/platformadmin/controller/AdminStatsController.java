package com.company.project.module.platformadmin.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.platformadmin.dto.response.AdminStatsResponse;
import com.company.project.module.platformadmin.service.AdminStatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
public class AdminStatsController {
    private final AdminStatsService service;

    @GetMapping("/stats/overview")
    public ApiResponse<AdminStatsResponse> overview() {
        return ApiResponse.success(service.overview());
    }
}
