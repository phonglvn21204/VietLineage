package com.company.project.module.auth.controller;

import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.dto.request.LoginRequest;
import com.company.project.module.auth.dto.request.ResetPasswordRequest;
import com.company.project.module.auth.dto.request.VerifyResetOtpRequest;
import com.company.project.module.auth.dto.response.LoginResponse;
import com.company.project.module.auth.repository.PasswordResetTokenRepository;
import com.company.project.module.auth.repository.RefreshTokenRepository;
import com.company.project.module.auth.service.AuthService;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.repository.UserRepository;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

/**
 * Forces a real failure INSIDE reset-password's transaction (after the
 * password row was updated, before commit) and proves password, reset-token
 * consumption, and refresh revocation roll back together.
 */
@SpringBootTest
class PasswordResetRollbackTest {

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordResetTokenRepository resetTokenRepository;

    @SpyBean
    private RefreshTokenRepository refreshTokenRepository;

    @MockBean
    private MailService mailService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void midTransactionFailure_rollsBackPasswordConsumeAndRevokes() {
        String email = "rp-" + UUID.randomUUID() + "@x.com";
        CreateUserRequest register = new CreateUserRequest();
        register.setEmail(email);
        register.setPassword("Password1");
        register.setFullName("Rp User");
        authService.register(register);
        ArgumentCaptor<String> verifyOtpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService, atLeastOnce()).sendEmailVerificationOtp(anyString(), verifyOtpCaptor.capture());
        com.company.project.module.auth.dto.request.VerifyEmailRequest verifyEmail =
                new com.company.project.module.auth.dto.request.VerifyEmailRequest();
        verifyEmail.setEmail(email);
        verifyEmail.setOtp(verifyOtpCaptor.getValue());
        authService.verifyEmail(verifyEmail);
        Mockito.reset(mailService);
        LoginRequest login = new LoginRequest();
        login.setEmail(email);
        login.setPassword("Password1");
        LoginResponse tokens = authService.login(login);
        Long userId = userRepository.findByEmail(email).orElseThrow().getId();
        String hashBefore = userRepository.findByEmail(email).orElseThrow().getPasswordHash();
        Instant changedAtBefore = userRepository.findByEmail(email).orElseThrow()
                .getPasswordChangedAt();
        assertThat(changedAtBefore).isNotNull();

        com.company.project.module.auth.dto.request.ForgotPasswordRequest forgot =
                new com.company.project.module.auth.dto.request.ForgotPasswordRequest();
        forgot.setEmail(email);
        authService.forgotPassword(forgot);
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService).sendPasswordResetOtp(anyString(), otpCaptor.capture());

        VerifyResetOtpRequest verify = new VerifyResetOtpRequest();
        verify.setEmail(email);
        verify.setOtp(otpCaptor.getValue());
        String resetToken = authService.verifyResetOtp(verify).getResetToken();

        doThrow(new RuntimeException("simulated persistence failure"))
                .when(refreshTokenRepository).saveAll(any());

        ResetPasswordRequest reset = new ResetPasswordRequest();
        reset.setResetToken(resetToken);
        reset.setNewPassword("Password2");
        assertThatThrownBy(() -> authService.resetPassword(reset))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("simulated");

        // Password untouched.
        String hashAfter = userRepository.findByEmail(email).orElseThrow().getPasswordHash();
        assertThat(hashAfter).isEqualTo(hashBefore);
        assertThat(passwordEncoder.matches("Password2", hashAfter)).isFalse();

        // The credential-age stamp rolled back with everything else: a failed
        // reset must never move passwordChangedAt.
        assertThat(userRepository.findByEmail(email).orElseThrow().getPasswordChangedAt())
                .isEqualTo(changedAtBefore);

        // Reset token not consumed and old session fully usable.
        assertThat(resetTokenRepository.findByUserId(userId))
                .allMatch(row -> row.getUsedAt() == null);
        assertThat(refreshTokenRepository.findByUserId(userId))
                .allMatch(row -> row.getRevokedAt() == null);
        com.company.project.module.auth.dto.request.RefreshRequest refresh =
                new com.company.project.module.auth.dto.request.RefreshRequest();
        refresh.setRefreshToken(tokens.getRefreshToken());
        assertThat(authService.refresh(refresh).getAccessToken()).isNotBlank();
    }
}

