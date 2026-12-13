package com.company.project.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.PlatformRole;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class PlatformAdminAccessDecisionBoundaryTest {
    private final EntityManager em = mock(EntityManager.class);
    private final PlatformAdminAccess access = new PlatformAdminAccess(em);

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void rejectsMissingAuthenticationAndNonLongPrincipalBeforeDatabaseRead() {
        assertDenied();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("42", null));
        assertDenied();
    }

    @Test
    void rejectsMissingLockedUser() {
        authenticate(42L);
        when(em.find(User.class, 42L, LockModeType.PESSIMISTIC_READ)).thenReturn(null);

        assertDenied();
    }

    @Test
    void rejectsInactiveUnverifiedAndNonAdminRows() {
        assertUserDenied(user(UserStatus.INACTIVE, true, PlatformRole.PLATFORM_ADMIN));
        assertUserDenied(user(UserStatus.ACTIVE, false, PlatformRole.PLATFORM_ADMIN));
        assertUserDenied(user(UserStatus.ACTIVE, true, PlatformRole.USER));
    }

    @Test
    void returnsFreshLockedActiveVerifiedPlatformAdmin() {
        authenticate(42L);
        User user = user(UserStatus.ACTIVE, true, PlatformRole.PLATFORM_ADMIN);
        when(em.find(User.class, 42L, LockModeType.PESSIMISTIC_READ)).thenReturn(user);

        assertThat(access.require()).isSameAs(user);

        verify(em).refresh(user, LockModeType.PESSIMISTIC_READ);
    }

    private void assertUserDenied(User user) {
        authenticate(42L);
        when(em.find(User.class, 42L, LockModeType.PESSIMISTIC_READ)).thenReturn(user);
        assertDenied();
        SecurityContextHolder.clearContext();
    }

    private User user(UserStatus status, boolean verified, PlatformRole role) {
        User user = mock(User.class);
        when(user.getStatus()).thenReturn(status);
        when(user.isEmailVerified()).thenReturn(verified);
        when(user.getPlatformRole()).thenReturn(role);
        return user;
    }

    private void authenticate(Long id) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(id, null));
    }

    private void assertDenied() {
        assertThatThrownBy(access::require).isInstanceOf(AccessDeniedException.class)
                .hasMessage("Platform administrator required");
    }
}
