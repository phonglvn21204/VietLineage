package com.company.project.common.security;

import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.PlatformRole;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Shared platform-admin gate. Reads the role back from the locked user row so
 * a stale token cannot keep authority after the role or account state changes.
 */
@Component
@RequiredArgsConstructor
public class PlatformAdminAccess {
    private final EntityManager em;

    public User require() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Long id)) {
            throw new AccessDeniedException("Platform administrator required");
        }
        User user = em.find(User.class, id, LockModeType.PESSIMISTIC_READ);
        if (user != null) {
            em.refresh(user, LockModeType.PESSIMISTIC_READ);
        }
        if (user == null || user.getStatus() != UserStatus.ACTIVE || !user.isEmailVerified()
                || user.getPlatformRole() != PlatformRole.PLATFORM_ADMIN) {
            throw new AccessDeniedException("Platform administrator required");
        }
        return user;
    }
}
