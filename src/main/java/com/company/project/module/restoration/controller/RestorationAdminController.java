package com.company.project.module.restoration.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.restoration.dto.response.RestorationResponse;
import com.company.project.module.restoration.dto.response.RestorationUsageResponse;
import com.company.project.module.restoration.enums.RestorationQuotaState;
import com.company.project.module.restoration.enums.RestorationStatus;
import com.company.project.module.restoration.service.RestorationService;
import java.time.Instant;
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
public class RestorationAdminController {
    private final RestorationService service;

    @GetMapping("/restoration-requests")
    public ApiResponse<PageResponse<RestorationResponse>> list(@RequestParam(required = false) Long clanId,
            @RequestParam(required = false) Long periodId, @RequestParam(required = false) RestorationStatus status,
            @RequestParam(required = false) RestorationQuotaState quotaState,
            @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(service.adminList(clanId, periodId, status, quotaState, from, to, page, size));
    }

    @GetMapping("/clans/{clanId}/retro-usage")
    public ApiResponse<RestorationUsageResponse> usage(@PathVariable Long clanId,
            @RequestParam(required = false) Long periodId) {
        return ApiResponse.success(service.adminUsage(clanId, periodId));
    }
}
