package com.company.project.module.audit.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.audit.dto.response.AdminAuditLogResponse;
import com.company.project.module.audit.service.AdminAuditService;
import com.company.project.module.audit.validator.AdminAuditInput;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
public class AdminAuditController {
    private final AdminAuditService service;

    @GetMapping("/audit-logs")
    public ApiResponse<PageResponse<AdminAuditLogResponse>> logs(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) Long entityId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return ApiResponse.success(service.logs(page, size, actorId, entityType, action, entityId,
                AdminAuditInput.time(from), AdminAuditInput.time(to)));
    }
}
