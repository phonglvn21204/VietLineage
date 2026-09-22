package com.company.project.controller;

import com.company.project.dto.request.CreateUserRequest;
import com.company.project.dto.request.VerifyEmailRequest;
import com.company.project.repository.EmailVerificationOtpRepository;
import com.company.project.repository.UserRepository;
import com.company.project.service.AuthService;
import com.company.project.service.MailService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

/**
 * Forces a real failure INSIDE email verification's transaction (after the
 * flag flip, before commit) and proves the flag and the OTP consumption roll
 * back together: a failed verification must leave the account unverified
 * with a still-usable code.
 */
@SpringBootTest
class EmailVerificationRollbackTest {

    @Autowired
    private AuthService authService;

    @SpyBean
    private UserRepository userRepository;

    @SpyBean
    private EmailVerificationOtpRepository verificationOtpRepository;

    @MockBean
    private MailService mailService;

    @Test
    void midTransactionFailure_rollsBackFlagAndConsume() {
        String email = "evrb-" + UUID.randomUUID() + "@x.com";
        CreateUserRequest register = new CreateUserRequest();
        register.setEmail(email);
        register.setPassword("Password1");
        register.setFullName("Evrb User");
        authService.register(register);
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService, atLeastOnce()).sendEmailVerificationOtp(anyString(), otpCaptor.capture());
        String otp = otpCaptor.getValue();
        Long userId = userRepository.findByEmail(email).orElseThrow().getId();

        // Fail on the user-row write inside verifyEmail; the OTP consume
        // must roll back with it.
        // Fail on the user-row write inside verifyEmail; the OTP consume
        // must roll back with it. Single-test class: the armed stub dies
        // with this context, so no restore is needed.
        doThrow(new RuntimeException("simulated persistence failure"))
                .when(userRepository).save(any());

        VerifyEmailRequest verify = new VerifyEmailRequest();
        verify.setEmail(email);
        verify.setOtp(otp);
        assertThatThrownBy(() -> authService.verifyEmail(verify))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("simulated");

        assertThat(userRepository.findByEmail(email).orElseThrow().isEmailVerified()).isFalse();
        assertThat(verificationOtpRepository.findByUserId(userId))
                .allMatch(row -> row.getUsedAt() == null);
    }
}
