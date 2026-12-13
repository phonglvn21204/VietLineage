package com.company.project.module.user.service.impl;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.exception.ValidationException;
import com.company.project.common.security.PlatformAdminAccess;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.user.dto.request.AdminUserStatusCommand;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.PlatformRole;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.Optional;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminUserServiceDecisionTest {
    @Mock private PlatformAdminAccess access;
    @Mock private UserRepository users;
    @Mock private AuditLogService audit;
    @Mock private EntityManager em;
    @Mock private TypedQuery<Long> counts;
    private AdminUserServiceImpl service;
    private User actor;

    @BeforeEach
    void fixture() {
        service = new AdminUserServiceImpl(access, users, audit, em);
        actor = user(1L, PlatformRole.PLATFORM_ADMIN, UserStatus.ACTIVE);
    }

    @Test
    void administratorCannotChangeOwnStatusOrUnknownAccount() {
        when(access.require()).thenReturn(actor);
        assertThatThrownBy(() -> service.changeStatus(1L, command("BANNED")))
                .isInstanceOf(BusinessException.class).hasMessageContaining("own status");
        when(users.findLockedById(2L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.changeStatus(2L, command("BANNED")))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void lastActiveAdministratorCannotBeBanned() {
        when(access.require()).thenReturn(actor);
        User target = user(2L, PlatformRole.PLATFORM_ADMIN, UserStatus.ACTIVE);
        when(users.findLockedById(2L)).thenReturn(Optional.of(target));
        when(users.countByPlatformRoleAndStatusAndIdNot(PlatformRole.PLATFORM_ADMIN, UserStatus.ACTIVE, 2L))
                .thenReturn(0L);
        assertThatThrownBy(() -> service.changeStatus(2L, command("BANNED")))
                .isInstanceOf(BusinessException.class).hasMessageContaining("last active");
        assertThat(target.getStatus()).isEqualTo(UserStatus.ACTIVE);
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void alreadySelectedStatusIsIdempotentAndDoesNotAudit() {
        when(access.require()).thenReturn(actor);
        User target = user(2L, PlatformRole.USER, UserStatus.INACTIVE);
        when(users.findLockedById(2L)).thenReturn(Optional.of(target));
        stubCounts();
        assertThat(service.changeStatus(2L, command("INACTIVE")).status()).isEqualTo(UserStatus.INACTIVE);
        verify(users, never()).saveAndFlush(any());
        verify(audit, never()).append(any());
    }

    @Test
    void administratorMayBanAnotherWhenOneActiveAdministratorRemains() {
        when(access.require()).thenReturn(actor);
        User target = user(2L, PlatformRole.PLATFORM_ADMIN, UserStatus.ACTIVE);
        when(users.findLockedById(2L)).thenReturn(Optional.of(target));
        when(users.countByPlatformRoleAndStatusAndIdNot(PlatformRole.PLATFORM_ADMIN, UserStatus.ACTIVE, 2L))
                .thenReturn(1L);
        stubCounts();
        assertThat(service.changeStatus(2L, command("BANNED")).status()).isEqualTo(UserStatus.BANNED);
        verify(users).saveAndFlush(target);
        verify(audit).append(any());
    }

    @Test
    void userListRejectsUnknownEnumFilters() {
        when(access.require()).thenReturn(actor);
        assertThatThrownBy(() -> service.users(0, 10, "UNKNOWN", null, null))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.users(0, 10, null, "UNKNOWN", null))
                .isInstanceOf(ValidationException.class);
        verify(users, never()).searchForAdministration(any(), any(), any(), any());
    }

    @Test
    void userListAcceptsOptionalEnumFiltersAndEmailSearch() {
        when(access.require()).thenReturn(actor);
        User target = user(2L, PlatformRole.USER, UserStatus.ACTIVE);
        when(users.searchForAdministration(any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(target)));
        assertThat(service.users(0, 10, null, "", null).getContent()).hasSize(1);
        assertThat(service.users(0, 10, "ACTIVE", "USER", "target@example.com").getContent())
                .hasSize(1);
    }

    @Test
    void statusChangeForNonAdministratorDoesNotRequireAnotherAdministrator() {
        when(access.require()).thenReturn(actor);
        User target = user(2L, PlatformRole.USER, UserStatus.ACTIVE);
        when(users.findLockedById(2L)).thenReturn(Optional.of(target));
        stubCounts();
        assertThat(service.changeStatus(2L, command("BANNED")).status()).isEqualTo(UserStatus.BANNED);
        verify(users, never()).countByPlatformRoleAndStatusAndIdNot(any(), any(), any());
    }

    @Test
    void reactivatingAdministratorDoesNotConsumeLastActiveAdminGuard() {
        when(access.require()).thenReturn(actor);
        User target = user(2L, PlatformRole.PLATFORM_ADMIN, UserStatus.INACTIVE);
        when(users.findLockedById(2L)).thenReturn(Optional.of(target));
        stubCounts();
        assertThat(service.changeStatus(2L, command("ACTIVE")).status()).isEqualTo(UserStatus.ACTIVE);
        verify(users, never()).countByPlatformRoleAndStatusAndIdNot(any(), any(), any());
    }

    private void stubCounts() {
        when(em.createQuery(anyString(), eq(Long.class))).thenReturn(counts);
        when(counts.setParameter(anyString(), any())).thenReturn(counts);
        when(counts.getSingleResult()).thenReturn(0L);
    }

    private User user(Long id, PlatformRole role, UserStatus status) {
        User user = new User();
        user.setId(id);
        user.setEmail("user" + id + "@example.com");
        user.setPlatformRole(role);
        user.setStatus(status);
        return user;
    }

    private AdminUserStatusCommand command(String status) {
        return new AdminUserStatusCommand(status, "ADMIN_REVIEW");
    }
}
