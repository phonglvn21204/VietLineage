package com.company.project.module.user.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.user.dto.request.AdminUserStatusCommand;
import com.company.project.module.user.dto.response.AdminUserResponse;
import com.company.project.module.user.service.AdminUserService;
import com.company.project.module.user.validator.AdminUserInput;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
public class AdminUserController {
    private final AdminUserService service;

    @GetMapping("/users")
    public ApiResponse<PageResponse<AdminUserResponse>> users(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String email) {
        return ApiResponse.success(service.users(page, size, status, role, email));
    }

    @GetMapping("/users/{id}")
    public ApiResponse<AdminUserResponse> user(@PathVariable Long id) {
        return ApiResponse.success(service.user(id));
    }

    @PatchMapping("/users/{id}/status")
    public ApiResponse<AdminUserResponse> changeStatus(@PathVariable Long id, @RequestBody String body,
            @RequestHeader("Content-Type") String type) {
        AdminUserInput.contentType(type);
        AdminUserStatusCommand command = AdminUserInput.status(body);
        return ApiResponse.success("User status updated", service.changeStatus(id, command));
    }
}
