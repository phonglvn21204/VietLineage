package com.company.project.module.user.dto.response;

import com.company.project.module.user.enums.PlatformRole;
import com.company.project.module.user.enums.UserStatus;
import java.time.LocalDateTime;

/**
 * Platform-admin view of an account. Exposes identity fields an operator needs
 * to locate and act on an account; never includes credential material.
 */
public record AdminUserResponse(Long id, String email, String fullName, UserStatus status,
        PlatformRole platformRole, boolean emailVerified, LocalDateTime createdAt, LocalDateTime updatedAt,
        Counts counts) {

    public record Counts(long ownedClans, long activeMemberships, long orders) {
    }
}
