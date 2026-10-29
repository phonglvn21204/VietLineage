package com.company.project.module.user.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.user.dto.request.AdminUserStatusCommand;
import com.company.project.module.user.dto.response.AdminUserResponse;

/**
 * Platform-admin account management. Authorization comes from
 * {@code PlatformAdminAccess}; no platform role change is exposed over HTTP.
 */
public interface AdminUserService {

    PageResponse<AdminUserResponse> users(int page, int size, String status, String role, String email);

    AdminUserResponse user(Long id);

    AdminUserResponse changeStatus(Long id, AdminUserStatusCommand command);
}
