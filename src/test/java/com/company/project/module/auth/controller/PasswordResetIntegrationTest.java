package com.company.project.module.auth.controller;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.UnauthorizedException;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.dto.request.LoginRequest;
import com.company.project.module.auth.dto.request.ResetPasswordRequest;
import com.company.project.module.auth.dto.request.VerifyResetOtpRequest;
import com.company.project.module.auth.dto.response.LoginResponse;
import com.company.project.module.auth.entity.PasswordResetOtp;
import com.company.project.module.auth.entity.PasswordResetToken;
import com.company.project.module.auth.repository.PasswordResetOtpRepository;
import com.company.project.module.auth.repository.PasswordResetTokenRepository;
import com.company.project.module.auth.repository.RefreshTokenRepository;
import com.company.project.module.auth.service.AuthService;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import com.company.project.common.service.mail.MailDeliveryException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Task 8: forgot-password / verify-otp / reset-password through the real
 * SecurityFilterChain. No real Resend API request is made: {@link MailService}
 * is mocked and the OTP is read back from the mock invocation.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PasswordResetIntegrationTest {

    private static final String PASSWORD = "Password1";
    private static final String NEW_PASSWORD = "Password2";
    private static final String PUBLIC_MESSAGE =
            "If the email is registered, a reset code will be sent";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordResetOtpRepository otpRepository;

    @Autowired
    private PasswordResetTokenRepository resetTokenRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private com.company.project.module.auth.service.MailQueueOutageGuard mailQueueOutageGuard;

    @MockBean
    private MailService mailService;

    private String uniqueEmail() {
        return "fp-" + UUID.randomUUID() + "@x.com";
    }

    private void register(String email, String password) {
        CreateUserRequest register = new CreateUserRequest();
        register.setEmail(email);
        register.setPassword(password);
        register.setFullName("Fp User");
        authService.register(register);
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService, atLeastOnce()).sendEmailVerificationOtp(anyString(), otpCaptor.capture());
        com.company.project.module.auth.dto.request.VerifyEmailRequest verify =
                new com.company.project.module.auth.dto.request.VerifyEmailRequest();
        verify.setEmail(email);
        verify.setOtp(otpCaptor.getValue());
        authService.verifyEmail(verify);
        Mockito.reset(mailService);
    }

    private LoginResponse login(String email, String password) {
        LoginRequest login = new LoginRequest();
        login.setEmail(email);
        login.setPassword(password);
        return authService.login(login);
    }

    private String forgotBody(String email) {
        return "{\"email\":\"" + email + "\"}";
    }

    /** Requests an OTP over HTTP and returns the code seen by the mail mock. */
    private String forgotOverHttp(String email) throws Exception {
        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(forgotBody(email)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value(PUBLIC_MESSAGE));
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService, times(1)).sendPasswordResetOtp(anyString(), otpCaptor.capture());
        Mockito.reset(mailService);
        return otpCaptor.getValue();
    }

    private String verifyOverHttp(String email, String otp) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/verify-reset-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"otp\":\"" + otp + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("OTP verified"))
                .andExpect(jsonPath("$.data.resetToken").exists())
                .andExpect(jsonPath("$.data.expiresIn").value(600))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).path("data").path("resetToken").asText();
    }

    private static String sha256Hex(String value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    private com.company.project.module.auth.dto.request.RefreshRequest refreshRequest(String token) {
        com.company.project.module.auth.dto.request.RefreshRequest request =
                new com.company.project.module.auth.dto.request.RefreshRequest();
        request.setRefreshToken(token);
        return request;
    }

    @Test
    void tc01_forgotPassword_validEmail_200() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);

        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(forgotBody(email)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value(PUBLIC_MESSAGE));
    }

    @Test
    void tc02_unknownEmail_samePublicResponse() throws Exception {
        String ghost = uniqueEmail();

        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(forgotBody(ghost)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value(PUBLIC_MESSAGE));

        verify(mailService, never()).sendPasswordResetOtp(anyString(), anyString());
    }

    @Test
    void tc03_badEmailFormat_400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(forgotBody("not-an-email")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verify(mailService, never()).sendPasswordResetOtp(anyString(), anyString());
    }

    @Test
    void tc04_mailServiceCalledForExistingEmail() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);

        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(forgotBody(email)))
                .andExpect(status().isOk());

        ArgumentCaptor<String> toCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService, times(1))
                .sendPasswordResetOtp(toCaptor.capture(), otpCaptor.capture());
        assertThat(toCaptor.getValue()).isEqualTo(email);
        assertThat(otpCaptor.getValue()).matches("[0-9]{6}");
    }

    @Test
    void tc05_otpStoredAsPepperedHash() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String otp = forgotOverHttp(email);

        Long userId = userRepository.findByEmail(email).orElseThrow().getId();
        PasswordResetOtp row = otpRepository.findByUserId(userId).stream()
                .filter(r -> r.getUsedAt() == null).findFirst().orElseThrow();
        assertThat(row.getOtpHash()).isNotEqualTo(otp);
        assertThat(row.getOtpHash()).hasSize(64);
        // HMAC-peppered, not a plain SHA-256 of the 6-digit code: offline
        // brute force of a leaked table is infeasible without the secret.
        assertThat(row.getOtpHash()).isNotEqualTo(sha256Hex(otp));
    }

    @Test
    void tc06_correctOtp_issuesResetToken() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String otp = forgotOverHttp(email);

        String resetToken = verifyOverHttp(email, otp);
        assertThat(resetToken).isNotBlank();

        Long userId = userRepository.findByEmail(email).orElseThrow().getId();
        List<PasswordResetToken> rows = resetTokenRepository.findByUserId(userId);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getTokenHash()).isEqualTo(sha256Hex(resetToken));
        assertThat(rows.get(0).getTokenHash()).isNotEqualTo(resetToken);
    }

    @Test
    void tc07_wrongOtp_rejected() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        forgotOverHttp(email);

        mockMvc.perform(post("/api/v1/auth/verify-reset-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"otp\":\"000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void tc08_expiredOtp_rejected() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String otp = forgotOverHttp(email);

        Long userId = userRepository.findByEmail(email).orElseThrow().getId();
        PasswordResetOtp row = otpRepository.findByUserId(userId).stream()
                .filter(r -> r.getUsedAt() == null).findFirst().orElseThrow();
        row.setExpiresAt(Instant.now().minusSeconds(60));
        otpRepository.saveAndFlush(row);

        mockMvc.perform(post("/api/v1/auth/verify-reset-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"otp\":\"" + otp + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid verification code"));
    }

    @Test
    void tc09_reusedOtp_rejected() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String otp = forgotOverHttp(email);
        verifyOverHttp(email, otp);

        mockMvc.perform(post("/api/v1/auth/verify-reset-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"otp\":\"" + otp + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void tc10_tooManyWrongAttempts_blocked() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String otp = forgotOverHttp(email);

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/v1/auth/verify-reset-otp")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + email + "\",\"otp\":\"000000\"}"))
                    .andExpect(status().isBadRequest());
        }
        // Even the correct code is now locked — same generic message.
        mockMvc.perform(post("/api/v1/auth/verify-reset-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"otp\":\"" + otp + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid verification code"));
    }

    @Test
    void tc11_validResetToken_resetsPassword() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String resetToken = verifyOverHttp(email, forgotOverHttp(email));

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resetToken\":\"" + resetToken
                                + "\",\"newPassword\":\"" + NEW_PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("Password reset successfully"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void tc12_wrongResetToken_rejected() throws Exception {
        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resetToken\":\"bogus-token\",\"newPassword\":\""
                                + NEW_PASSWORD + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void tc13_expiredResetToken_rejected() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String resetToken = verifyOverHttp(email, forgotOverHttp(email));

        Long userId = userRepository.findByEmail(email).orElseThrow().getId();
        PasswordResetToken row = resetTokenRepository.findByUserId(userId).stream()
                .findFirst().orElseThrow();
        row.setExpiresAt(Instant.now().minusSeconds(60));
        resetTokenRepository.saveAndFlush(row);

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resetToken\":\"" + resetToken
                                + "\",\"newPassword\":\"" + NEW_PASSWORD + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void tc14_reusedResetToken_rejected() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String resetToken = verifyOverHttp(email, forgotOverHttp(email));
        String body = "{\"resetToken\":\"" + resetToken
                + "\",\"newPassword\":\"" + NEW_PASSWORD + "\"}";

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Reset token has already been used"));
    }

    @Test
    void tc15_newPasswordStoredAsBcryptHash() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String resetToken = verifyOverHttp(email, forgotOverHttp(email));

        ResetPasswordRequest reset = new ResetPasswordRequest();
        reset.setResetToken(resetToken);
        reset.setNewPassword(NEW_PASSWORD);
        authService.resetPassword(reset);

        User user = userRepository.findByEmail(email).orElseThrow();
        assertThat(passwordEncoder.matches(NEW_PASSWORD, user.getPasswordHash())).isTrue();
        assertThat(user.getPasswordHash()).isNotEqualTo(NEW_PASSWORD);
        assertThat(user.getPasswordHash()).startsWith("$2");
    }

    @Test
    void tc16_oldPasswordLoginFails() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String resetToken = verifyOverHttp(email, forgotOverHttp(email));

        ResetPasswordRequest reset = new ResetPasswordRequest();
        reset.setResetToken(resetToken);
        reset.setNewPassword(NEW_PASSWORD);
        authService.resetPassword(reset);

        assertThatThrownBy(() -> login(email, PASSWORD))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void tc17_newPasswordLoginSucceeds() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String resetToken = verifyOverHttp(email, forgotOverHttp(email));

        ResetPasswordRequest reset = new ResetPasswordRequest();
        reset.setResetToken(resetToken);
        reset.setNewPassword(NEW_PASSWORD);
        authService.resetPassword(reset);

        assertThat(login(email, NEW_PASSWORD).getAccessToken()).isNotBlank();
    }

    @Test
    void tc18_preResetRefreshRejected() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        LoginResponse before = login(email, PASSWORD);
        String resetToken = verifyOverHttp(email, forgotOverHttp(email));

        ResetPasswordRequest reset = new ResetPasswordRequest();
        reset.setResetToken(resetToken);
        reset.setNewPassword(NEW_PASSWORD);
        authService.resetPassword(reset);

        assertThatThrownBy(() -> authService.refresh(refreshRequest(before.getRefreshToken())))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void tc19_otherUserUnaffected() throws Exception {
        String emailA = uniqueEmail();
        String emailB = uniqueEmail();
        register(emailA, PASSWORD);
        register(emailB, PASSWORD);
        LoginResponse loginB = login(emailB, PASSWORD);
        String resetTokenA = verifyOverHttp(emailA, forgotOverHttp(emailA));

        ResetPasswordRequest reset = new ResetPasswordRequest();
        reset.setResetToken(resetTokenA);
        reset.setNewPassword(NEW_PASSWORD);
        authService.resetPassword(reset);

        assertThat(authService.refresh(refreshRequest(loginB.getRefreshToken()))
                .getAccessToken()).isNotBlank();
        User userB = userRepository.findByEmail(emailB).orElseThrow();
        assertThat(passwordEncoder.matches(PASSWORD, userB.getPasswordHash())).isTrue();
    }

    @Test
    void tc20_concurrentSameResetToken_singleWinner() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String resetToken = verifyOverHttp(email, forgotOverHttp(email));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger winners = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        try {
            Future<?> first = pool.submit(() -> {
                try {
                    start.await();
                    ResetPasswordRequest reset = new ResetPasswordRequest();
                    reset.setResetToken(resetToken);
                    reset.setNewPassword(NEW_PASSWORD);
                    authService.resetPassword(reset);
                    winners.incrementAndGet();
                } catch (BadRequestException e) {
                    rejected.incrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            Future<?> second = pool.submit(() -> {
                try {
                    start.await();
                    ResetPasswordRequest reset = new ResetPasswordRequest();
                    reset.setResetToken(resetToken);
                    reset.setNewPassword(NEW_PASSWORD);
                    authService.resetPassword(reset);
                    winners.incrementAndGet();
                } catch (BadRequestException e) {
                    rejected.incrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            start.countDown();
            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(winners.get()).isEqualTo(1);
        assertThat(rejected.get()).isEqualTo(1);
        assertThat(login(email, NEW_PASSWORD).getAccessToken()).isNotBlank();
    }

    @Test
    void tc21_resetVsRefresh_noSuccessorEscapes() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        LoginResponse before = login(email, PASSWORD);
        String resetToken = verifyOverHttp(email, forgotOverHttp(email));
        String oldRefresh = before.getRefreshToken();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<String> successor = new AtomicReference<>();
        AtomicReference<Throwable> resetError = new AtomicReference<>();
        try {
            Future<?> refreshJob = pool.submit(() -> {
                try {
                    start.await();
                    successor.set(authService.refresh(refreshRequest(oldRefresh)).getRefreshToken());
                } catch (UnauthorizedException e) {
                    successor.set(null);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            Future<?> resetJob = pool.submit(() -> {
                try {
                    start.await();
                    ResetPasswordRequest reset = new ResetPasswordRequest();
                    reset.setResetToken(resetToken);
                    reset.setNewPassword(NEW_PASSWORD);
                    authService.resetPassword(reset);
                } catch (Throwable e) {
                    resetError.set(e);
                }
            });
            start.countDown();
            refreshJob.get(30, TimeUnit.SECONDS);
            resetJob.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(resetError.get()).isNull();
        assertThat(login(email, NEW_PASSWORD).getAccessToken()).isNotBlank();
        assertThatThrownBy(() -> authService.refresh(refreshRequest(oldRefresh)))
                .isInstanceOf(UnauthorizedException.class);
        if (successor.get() != null) {
            assertThatThrownBy(() -> authService.refresh(refreshRequest(successor.get())))
                    .isInstanceOf(UnauthorizedException.class);
        }
    }

    @Test
    void tc22_resetEndpointsPublicWithoutToken() throws Exception {
        // Forgot works with no token (unknown address drains the same path).
        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(forgotBody(uniqueEmail())))
                .andExpect(status().isOk());

        // Verify/reject paths answer 400, never 401, without any token.
        mockMvc.perform(post("/api/v1/auth/verify-reset-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + uniqueEmail() + "\",\"otp\":\"123456\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resetToken\":\"bogus\",\"newPassword\":\"" + NEW_PASSWORD + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void tc23_protectedApisStillRequireToken() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/v1/users/me/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + PASSWORD
                                + "\",\"newPassword\":\"" + NEW_PASSWORD + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tc24_existingFlowsStillWork() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        LoginResponse tokens = login(email, PASSWORD);

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + tokens.getAccessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value(email));

        mockMvc.perform(post("/api/v1/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + tokens.getRefreshToken() + "\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + tokens.getRefreshToken() + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tc25_limitsStaySilent_noExtraMail() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        forgotOverHttp(email);

        // Second request inside the 60s cooldown: same generic 200,
        // and no second mail leaves the server.
        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(forgotBody(email)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value(PUBLIC_MESSAGE));
        verify(mailService, never()).sendPasswordResetOtp(anyString(), anyString());

        // Hourly cap: five sends inside the last hour, all outside the
        // 60s cooldown. Backdated with native SQL: JPA auditing would
        // overwrite a preset createdAt on save.
        String capped = uniqueEmail();
        register(capped, PASSWORD);
        User user = userRepository.findByEmail(capped).orElseThrow();
        for (int i = 0; i < 5; i++) {
            PasswordResetOtp row = PasswordResetOtp.builder()
                    .user(user)
                    .otpHash("hash" + i)
                    .expiresAt(Instant.now().plusSeconds(300))
                    .usedAt(Instant.now())
                    .build();
            otpRepository.saveAndFlush(row);
            jdbcTemplate.update("update password_reset_otps set created_at = ? where id = ?",
                    Timestamp.valueOf(LocalDateTime.now().minusMinutes(59 - i)), row.getId());
        }

        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(forgotBody(capped)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value(PUBLIC_MESSAGE));
        verify(mailService, never()).sendPasswordResetOtp(anyString(), anyString());
    }

    @Test
    void tc26_queueFailure_uniform503AndNoOtpRow() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        Long userId = userRepository.findByEmail(email).orElseThrow().getId();
        try {
            doThrow(new MailDeliveryException("simulated queue rejection"))
                    .when(mailService).sendPasswordResetOtp(anyString(), anyString());

            // Registered address: outage, not success.
            mockMvc.perform(post("/api/v1/auth/forgot-password")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(forgotBody(email)))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.status").value(503))
                    .andExpect(jsonPath("$.message").value(
                            "Email service temporarily unavailable"));

            // Rolled back with the failed transaction: no code exists.
            assertThat(otpRepository.findFirstByUserIdOrderByIdDesc(userId)).isEmpty();

            // Unknown address during the same outage: identical 503, so the
            // outage response cannot tell the two cases apart.
            mockMvc.perform(post("/api/v1/auth/forgot-password")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(forgotBody(uniqueEmail())))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.status").value(503))
                    .andExpect(jsonPath("$.message").value(
                            "Email service temporarily unavailable"));
        } finally {
            Mockito.reset(mailService);
            mailQueueOutageGuard.markUp();
        }
    }

    @Test
    void cooldownResponseIndistinguishableFromUnknown() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        forgotOverHttp(email); // arms the 60s cooldown for this address

        String limited = mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(forgotBody(email)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String unknown = mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(forgotBody(uniqueEmail())))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        JsonNode limitedJson = objectMapper.readTree(limited);
        JsonNode unknownJson = objectMapper.readTree(unknown);
        assertThat(limitedJson.path("status").asInt())
                .isEqualTo(unknownJson.path("status").asInt());
        assertThat(limitedJson.path("message").asText())
                .isEqualTo(unknownJson.path("message").asText());
        assertThat(limitedJson.has("data")).isEqualTo(unknownJson.has("data"));
    }

    @Test
    void verifyOtp_unknownEmail_400() throws Exception {        mockMvc.perform(post("/api/v1/auth/verify-reset-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + uniqueEmail() + "\",\"otp\":\"123456\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid verification code"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void register_initializesPasswordChangedAt() {
        String email = uniqueEmail();
        register(email, PASSWORD);

        assertThat(userRepository.findByEmail(email).orElseThrow().getPasswordChangedAt())
                .isNotNull();
    }

    @Test
    void tc27_verifyOtp_returnsPasswordChangedAtOnlyOnSuccess() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        Instant registeredAt = userRepository.findByEmail(email).orElseThrow()
                .getPasswordChangedAt();
        assertThat(registeredAt).isNotNull();

        String otp = forgotOverHttp(email);
        String body = mockMvc.perform(post("/api/v1/auth/verify-reset-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"otp\":\"" + otp + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("OTP verified"))
                .andExpect(jsonPath("$.data.passwordChangedAt").exists())
                .andReturn().getResponse().getContentAsString();
        Instant reported = Instant.parse(objectMapper.readTree(body)
                .path("data").path("passwordChangedAt").asText());
        assertThat(reported).isEqualTo(registeredAt);

        // A rejected verification discloses nothing: no data node at all.
        mockMvc.perform(post("/api/v1/auth/verify-reset-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"otp\":\"000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void tc28_verifyOtp_inactiveAccount_401WithoutConsumingCode() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String otp = forgotOverHttp(email);
        Long userId = userRepository.findByEmail(email).orElseThrow().getId();

        // Deactivated AFTER the code was issued: the locked read has to see the
        // current row, never a snapshot taken earlier in the request.
        User user = userRepository.findByEmail(email).orElseThrow();
        user.setStatus(UserStatus.INACTIVE);
        userRepository.saveAndFlush(user);

        mockMvc.perform(post("/api/v1/auth/verify-reset-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"otp\":\"" + otp + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Account is not active"));

        // Rejected before consuming, so the code survives for a reactivation.
        assertThat(otpRepository.findByUserId(userId))
                .allMatch(row -> row.getUsedAt() == null);
        assertThat(resetTokenRepository.findByUserId(userId)).isEmpty();
    }

    @Test
    void tc29_resetSamePassword_400_keepsTokenAndSessions() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        LoginResponse before = login(email, PASSWORD);
        String resetToken = verifyOverHttp(email, forgotOverHttp(email));
        Long userId = userRepository.findByEmail(email).orElseThrow().getId();
        User stored = userRepository.findByEmail(email).orElseThrow();
        String hashBefore = stored.getPasswordHash();
        Instant changedAtBefore = stored.getPasswordChangedAt();
        assertThat(changedAtBefore).isNotNull();

        // The "new" password is the one already in use.
        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resetToken\":\"" + resetToken
                                + "\",\"newPassword\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value(
                        "New password must be different from current password"));

        User unchanged = userRepository.findByEmail(email).orElseThrow();
        assertThat(unchanged.getPasswordHash()).isEqualTo(hashBefore);
        assertThat(passwordEncoder.matches(PASSWORD, unchanged.getPasswordHash())).isTrue();
        assertThat(unchanged.getPasswordChangedAt()).isEqualTo(changedAtBefore);
        // Nothing consumed, nothing revoked: the token is still usable and the
        // pre-existing session survives.
        assertThat(resetTokenRepository.findByUserId(userId))
                .allMatch(row -> row.getUsedAt() == null);
        assertThat(refreshTokenRepository.findByUserId(userId))
                .allMatch(row -> row.getRevokedAt() == null);
        assertThat(authService.refresh(refreshRequest(before.getRefreshToken())).getAccessToken())
                .isNotBlank();
    }
}

