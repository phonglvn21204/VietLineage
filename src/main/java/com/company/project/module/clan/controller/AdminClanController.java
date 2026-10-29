package com.company.project.module.clan.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.dto.response.AdminClanResponse;
import com.company.project.module.clan.dto.response.AdminClanSummaryResponse;
import com.company.project.module.clan.service.AdminClanService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
public class AdminClanController {
    private final AdminClanService service;

    @GetMapping("/clans")
    public ApiResponse<PageResponse<AdminClanSummaryResponse>> clans(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String name) {
        return ApiResponse.success(service.clans(page, size, name));
    }

    @GetMapping("/clans/{id}")
    public ApiResponse<AdminClanResponse> clan(@PathVariable Long id) {
        return ApiResponse.success(service.clan(id));
    }
}
