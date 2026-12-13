package com.company.project.common.security;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PlatformAdminAccessBoundaryTest {
    private final EntityManager em = mock(EntityManager.class);
    private final PlatformAdminAccess gate = new PlatformAdminAccess(em);

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void staleTokenCannotAuthorizeWithoutCurrentVerifiedAdminRow() {
        assertDenied();
        authenticate("2");
        assertDenied();
        authenticate(2L);
        assertDenied();

        User user = User.builder().id(2L).status(UserStatus.INACTIVE).emailVerified(false)
                .platformRole(PlatformRole.PLATFORM_ADMIN).build();
        when(em.find(User.class, 2L, LockModeType.PESSIMISTIC_READ)).thenReturn(user);
        assertDenied();
        user.setStatus(UserStatus.ACTIVE);
        assertDenied();
        user.setEmailVerified(true);
        user.setPlatformRole(PlatformRole.USER);
        assertDenied();
        user.setPlatformRole(PlatformRole.PLATFORM_ADMIN);
        assertThat(gate.require()).isSameAs(user);
    }

    private static void authenticate(Object principal) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, "unused"));
    }

    private void assertDenied() {
        assertThatThrownBy(gate::require).isInstanceOf(AccessDeniedException.class);
    }
}
