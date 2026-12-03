package com.company.project.module.clan.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.UnauthorizedException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class ClanAuthorizationTest {
    private final UserRepository users = mock(UserRepository.class);
    private final ClanAuthorization authorization = new ClanAuthorization(users);

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void trustsAuthenticatedLongPrincipalAndActiveOwner() {
        authenticate(7L);
        User owner = User.builder().id(7L).status(UserStatus.ACTIVE).build();
        when(users.findById(7L)).thenReturn(Optional.of(owner));

        assertThat(authorization.callerId()).isEqualTo(7L);
        assertThat(authorization.caller()).isSameAs(owner);
        authorization.requireOwner(Clan.builder().owner(owner).build());
    }

    @Test
    void rejectsMissingAuthenticationInactiveCallerAndNonOwner() {
        assertThatThrownBy(authorization::callerId).isInstanceOf(UnauthorizedException.class);
        authenticate(7L);
        when(users.findById(7L)).thenReturn(Optional.of(User.builder().id(7L).status(UserStatus.INACTIVE).build()));
        assertThatThrownBy(authorization::caller).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> authorization.requireOwner(Clan.builder().owner(null).build()))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> authorization.requireOwner(Clan.builder().owner(User.builder().id(8L).build()).build()))
                .isInstanceOf(AccessDeniedException.class);
    }

    private void authenticate(Long id) {
        TestingAuthenticationToken token = new TestingAuthenticationToken(id, null);
        token.setAuthenticated(true);
        SecurityContextHolder.getContext().setAuthentication(token);
    }
}
