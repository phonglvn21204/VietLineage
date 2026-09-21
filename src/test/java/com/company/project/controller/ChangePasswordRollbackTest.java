package com.company.project.controller;

import com.company.project.dto.request.ChangePasswordRequest;
import com.company.project.dto.request.CreateUserRequest;
import com.company.project.dto.request.LoginRequest;
import com.company.project.dto.request.RefreshRequest;
import com.company.project.dto.response.LoginResponse;
import com.company.project.repository.RefreshTokenRepository;
import com.company.project.repository.UserRepository;
import com.company.project.service.AuthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

/**
 * Forces a real failure INSIDE change-password's transaction (after the
 * password row was updated, before commit) and proves both sides roll back
 * together: neither a half-changed password nor a half-revoked token set.
 */
@SpringBootTest
class ChangePasswordRollbackTest {

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @SpyBean
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void midTransactionFailure_rollsBackPasswordAndRevokes() {
        String email = "rb-" + UUID.randomUUID() + "@x.com";
        CreateUserRequest register = new CreateUserRequest();
        register.setEmail(email);
        register.setPassword("Password1");
        register.setFullName("Rb User");
        authService.register(register);
        LoginRequest login = new LoginRequest();
        login.setEmail(email);
        login.setPassword("Password1");
        LoginResponse tokens = authService.login(login);
        Long userId = userRepository.findByEmail(email).orElseThrow().getId();
        String hashBefore = userRepository.findByEmail(email).orElseThrow().getPasswordHash();
        Instant changedAtBefore = userRepository.findByEmail(email).orElseThrow()
                .getPasswordChangedAt();
        assertThat(changedAtBefore).isNotNull();

        // Fail after the password update but before commit. findByUserId
        // keeps its real behavior through the spy; only saveAll explodes.
        doThrow(new RuntimeException("simulated persistence failure"))
                .when(refreshTokenRepository).saveAll(any());

        ChangePasswordRequest change = new ChangePasswordRequest();
        change.setCurrentPassword("Password1");
        change.setNewPassword("Password2");
        assertThatThrownBy(() -> authService.changePassword(userId, change))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("simulated");

        // Password rolled back: old hash intact, new password does not match.
        String hashAfter = userRepository.findByEmail(email).orElseThrow().getPasswordHash();
        assertThat(hashAfter).isEqualTo(hashBefore);
        assertThat(passwordEncoder.matches("Password2", hashAfter)).isFalse();
        assertThat(passwordEncoder.matches("Password1", hashAfter)).isTrue();

        // The stamp did not move either: a rolled-back change leaves no trace.
        assertThat(userRepository.findByEmail(email).orElseThrow().getPasswordChangedAt())
                .isEqualTo(changedAtBefore);

        // No partial revoke: every row is still unrevoked and usable.
        assertThat(refreshTokenRepository.findByUserId(userId))
                .allMatch(row -> row.getRevokedAt() == null);
        RefreshRequest refresh = new RefreshRequest();
        refresh.setRefreshToken(tokens.getRefreshToken());
        assertThat(authService.refresh(refresh).getAccessToken()).isNotBlank();
    }
}
