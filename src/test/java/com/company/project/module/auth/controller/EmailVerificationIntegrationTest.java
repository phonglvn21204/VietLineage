package com.company.project.module.auth.controller;

import com.company.project.common.exception.UnauthorizedException;
import com.company.project.common.service.mail.MailService;
import com.company.project.common.service.mail.MailDeliveryException;
import com.company.project.module.auth.dto.request.LoginRequest;
import com.company.project.module.auth.dto.request.VerifyEmailRequest;
import com.company.project.module.auth.dto.response.LoginResponse;
import com.company.project.module.auth.entity.EmailVerificationOtp;
import com.company.project.module.auth.repository.EmailVerificationOtpRepository;
import com.company.project.module.auth.repository.RefreshTokenRepository;
import com.company.project.module.auth.service.AuthService;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.atMostOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Task 9: email verification & account activation through the real
 * SecurityFilterChain. No real Resend API request is made: {@link MailService}
 * is mocked and OTPs are read back from the mock invocations.
 */
@SpringBootTest
@AutoConfigureMockMvc
class EmailVerificationIntegrationTest {

    private static final String PASSWORD = "Password1";
    private static final String RESEND_MESSAGE =
            "If the email is registered and not yet verified, a verification code will be sent";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EmailVerificationOtpRepository verificationOtpRepository;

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
        return "ev-" + UUID.randomUUID() + "@x.com";
    }

    private String register(String email) {
        CreateUserRequest register = new CreateUserRequest();
        register.setEmail(email);
        register.setPassword(PASSWORD);
        register.setFullName("Ev User");
        authService.register(register);
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService, atLeastOnce()).sendEmailVerificationOtp(anyString(), otpCaptor.capture());
        return otpCaptor.getValue();
    }

    private LoginResponse login(String email, String password) {
        LoginRequest login = new LoginRequest();
        login.setEmail(email);
        login.setPassword(password);
        return authService.login(login);
    }

    private void verifyOverService(String email, String otp) {
        VerifyEmailRequest verify = new VerifyEmailRequest();
        verify.setEmail(email);
        verify.setOtp(otp);
        authService.verifyEmail(verify);
    }

    private Long userIdOf(String email) {
        return userRepository.findByEmail(email).orElseThrow().getId();
    }

    @Test
    void tc01_register_createsUnverifiedUser() {
        String email = uniqueEmail();
        register(email);

        User user = userRepository.findByEmail(email).orElseThrow();
        assertThat(user.isEmailVerified()).isFalse();
        assertThat(user.getPasswordChangedAt()).isNotNull();
    }

    @Test
    void tc02_register_sendsVerificationMail() throws Exception {
        String email = uniqueEmail();
        register(email);

        ArgumentCaptor<String> toCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService, atLeastOnce())
                .sendEmailVerificationOtp(toCaptor.capture(), otpCaptor.capture());
        assertThat(toCaptor.getValue()).isEqualTo(email);
        assertThat(otpCaptor.getValue()).matches("[0-9]{6}");
    }

    @Test
    void tc05_loginBeforeVerify_403() throws Exception {
        String email = uniqueEmail();
        register(email);

        String body = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Email verification required"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("accessToken");
    }

    @Test
    void tc06_wrongPassword_hidesVerifiedState() throws Exception {
        String email = uniqueEmail();
        register(email);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"WrongPass9\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void tc07_correctOtp_verifies() {
        String email = uniqueEmail();
        String otp = register(email);

        verifyOverService(email, otp);

        assertThat(userRepository.findByEmail(email).orElseThrow().isEmailVerified()).isTrue();
    }

    @Test
    void tc08_loginAfterVerify_200() {
        String email = uniqueEmail();
        verifyOverService(email, register(email));

        assertThat(login(email, PASSWORD).getAccessToken()).isNotBlank();
    }

    @Test
    void tc09_loginAfterVerify_createsFamily() throws Exception {
        String email = uniqueEmail();
        verifyOverService(email, register(email));
        LoginResponse tokens = login(email, PASSWORD);

        Long userId = userIdOf(email);
        assertThat(refreshTokenRepository.findByUserId(userId)).hasSize(1);
        assertThat(refreshTokenRepository.findByUserId(userId).get(0).getFamilyId()).isNotBlank();
        assertThat(tokens.getAccessToken()).isNotBlank();
    }

    @Test
    void tc10_wrongOtp_400() throws Exception {
        String email = uniqueEmail();
        register(email);

        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"otp\":\"000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid verification code"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void tc11_expiredOtp_400() throws Exception {
        String email = uniqueEmail();
        register(email);
        Long userId = userIdOf(email);

        EmailVerificationOtp row = verificationOtpRepository.findByUserId(userId).stream()
                .filter(r -> r.getUsedAt() == null).findFirst().orElseThrow();
        row.setExpiresAt(Instant.now().minusSeconds(60));
        verificationOtpRepository.saveAndFlush(row);

        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"otp\":\"000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid verification code"));
    }

    @Test
    void tc12_usedOtp_rejected() throws Exception {
        String email = uniqueEmail();
        String otp = register(email);
        verifyOverService(email, otp);

        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"otp\":\"" + otp + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void tc13_tooManyWrongAttempts_blocked() throws Exception {
        String email = uniqueEmail();
        String otp = register(email);

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/v1/auth/verify-email")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + email + "\",\"otp\":\"000000\"}"))
                    .andExpect(status().isBadRequest());
        }
        // Even the correct code is now locked — same generic message.
        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"otp\":\"" + otp + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid verification code"));
        assertThat(userRepository.findByEmail(email).orElseThrow().isEmailVerified()).isFalse();
    }

    @Test
    void tc14_resendInCooldown_silentNoMail() throws Exception {
        String email = uniqueEmail();
        register(email);
        Mockito.reset(mailService);

        mockMvc.perform(post("/api/v1/auth/resend-verification-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value(RESEND_MESSAGE));
        verify(mailService, never()).sendEmailVerificationOtp(anyString(), anyString());
    }

    @Test
    void tc15_resendOverQuota_silentNoMail() throws Exception {
        String email = uniqueEmail();
        register(email);
        Mockito.reset(mailService);
        Long userId = userIdOf(email);

        for (int i = 0; i < 5; i++) {
            EmailVerificationOtp row = EmailVerificationOtp.builder()
                    .user(userRepository.findByEmail(email).orElseThrow())
                    .otpHash("hash" + i)
                    .expiresAt(Instant.now().plusSeconds(300))
                    .usedAt(Instant.now())
                    .build();
            verificationOtpRepository.saveAndFlush(row);
            jdbcTemplate.update("update email_verification_otps set created_at = ? where id = ?",
                    Timestamp.valueOf(LocalDateTime.now().minusMinutes(59 - i)), row.getId());
        }

        mockMvc.perform(post("/api/v1/auth/resend-verification-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value(RESEND_MESSAGE));
        verify(mailService, never()).sendEmailVerificationOtp(anyString(), anyString());
        assertThat(userId).isNotNull();
    }

    @Test
    void tc16_resendUnknownEmail_generic() throws Exception {
        mockMvc.perform(post("/api/v1/auth/resend-verification-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + uniqueEmail() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value(RESEND_MESSAGE));
        verify(mailService, never()).sendEmailVerificationOtp(anyString(), anyString());
    }

    @Test
    void tc17_resendVerifiedEmail_noMail() throws Exception {
        String email = uniqueEmail();
        verifyOverService(email, register(email));
        Mockito.reset(mailService);

        mockMvc.perform(post("/api/v1/auth/resend-verification-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value(RESEND_MESSAGE));
        verify(mailService, never()).sendEmailVerificationOtp(anyString(), anyString());
    }

    @Test
    void tc18_oldOtpDeadAfterResend() throws Exception {
        String email = uniqueEmail();
        String first = register(email);
        Long userId = userIdOf(email);

        // Age the first row past the cooldown without touching mail mocks.
        EmailVerificationOtp row = verificationOtpRepository.findByUserId(userId).stream()
                .filter(r -> r.getUsedAt() == null).findFirst().orElseThrow();
        jdbcTemplate.update("update email_verification_otps set created_at = ? where id = ?",
                Timestamp.valueOf(LocalDateTime.now().minusMinutes(2)), row.getId());
        Mockito.reset(mailService);

        mockMvc.perform(post("/api/v1/auth/resend-verification-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk());
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService, atLeastOnce())
                .sendEmailVerificationOtp(anyString(), otpCaptor.capture());
        String second = otpCaptor.getValue();

        // Old code is superseded...
        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"otp\":\"" + first + "\"}"))
                .andExpect(status().isBadRequest());
        // ...new code works.
        verifyOverService(email, second);
        assertThat(userRepository.findByEmail(email).orElseThrow().isEmailVerified()).isTrue();
    }

    @Test
    void tc19_concurrentSameOtp_singleWinner() throws Exception {
        String email = uniqueEmail();
        String otp = register(email);
        Long userId = userIdOf(email);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger winners = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        try {
            Future<?> first = pool.submit(() -> {
                try {
                    start.await();
                    com.company.project.module.auth.dto.request.VerifyEmailRequest verify =
                            new com.company.project.module.auth.dto.request.VerifyEmailRequest();
                    verify.setEmail(email);
                    verify.setOtp(otp);
                    authService.verifyEmail(verify);
                    winners.incrementAndGet();
                } catch (com.company.project.common.exception.BadRequestException e) {
                    rejected.incrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            Future<?> second = pool.submit(() -> {
                try {
                    start.await();
                    com.company.project.module.auth.dto.request.VerifyEmailRequest verify =
                            new com.company.project.module.auth.dto.request.VerifyEmailRequest();
                    verify.setEmail(email);
                    verify.setOtp(otp);
                    authService.verifyEmail(verify);
                    winners.incrementAndGet();
                } catch (com.company.project.common.exception.BadRequestException e) {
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
        assertThat(userRepository.findByEmail(email).orElseThrow().isEmailVerified()).isTrue();
        assertThat(userId).isNotNull();
    }

    @Test
    void tc20_verifyDoesNotReactivateLockedAccount() throws Exception {
        String email = uniqueEmail();
        String otp = register(email);

        User user = userRepository.findByEmail(email).orElseThrow();
        user.setStatus(UserStatus.INACTIVE);
        userRepository.saveAndFlush(user);

        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"otp\":\"" + otp + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Account is not active"));

        // Code unconsumed, account still locked and unverified.
        assertThat(verificationOtpRepository.findByUserId(userIdOf(email)))
                .allMatch(r -> r.getUsedAt() == null);
        User still = userRepository.findByEmail(email).orElseThrow();
        assertThat(still.getStatus()).isEqualTo(UserStatus.INACTIVE);
        assertThat(still.isEmailVerified()).isFalse();

        // Resend to a locked account stays silent as well.
        Mockito.reset(mailService);
        mockMvc.perform(post("/api/v1/auth/resend-verification-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(RESEND_MESSAGE));
        verify(mailService, never()).sendEmailVerificationOtp(anyString(), anyString());
    }

    @Test
    void tc21_registerQueueFailure_503AndRetryWorks() throws Exception {
        String email = uniqueEmail();
        try {
            org.mockito.Mockito.doThrow(new MailDeliveryException("simulated queue rejection"))
                    .when(mailService).sendEmailVerificationOtp(anyString(), anyString());

            mockMvc.perform(post("/api/v1/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + email + "\",\"password\":\"Password1\",\"fullName\":\"Ev User\"}"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.status").value(503));

            // Rolled back with the failed transaction: the address is free.
            assertThat(userRepository.findByEmail(email)).isEmpty();
        } finally {
            Mockito.reset(mailService);
        }

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Password1\",\"fullName\":\"Ev User\"}"))
                .andExpect(status().isCreated());
        assertThat(userRepository.findByEmail(email)).isPresent();
    }

    @Test
    void tc23_legacyVerifiedUser_loginWithoutVerify() {
        String email = uniqueEmail();
        // A row as it exists for accounts created before Task 9: verified.
        User legacy = User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(PASSWORD))
                .fullName("Legacy User")
                .status(UserStatus.ACTIVE)
                .emailVerified(true)
                .passwordChangedAt(Instant.now())
                .build();
        userRepository.saveAndFlush(legacy);

        assertThat(login(email, PASSWORD).getAccessToken()).isNotBlank();
    }

    @Test
    void cooldownResponseIndistinguishableFromUnknown() throws Exception {
        String email = uniqueEmail();
        register(email); // arms the 60s cooldown for this address

        String limited = mockMvc.perform(post("/api/v1/auth/resend-verification-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String unknown = mockMvc.perform(post("/api/v1/auth/resend-verification-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + uniqueEmail() + "\"}"))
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
    void queueOutageResponseIndistinguishableForUnknown() throws Exception {
        String email = uniqueEmail();
        register(email);
        try {
            org.mockito.Mockito.doThrow(new MailDeliveryException("simulated queue rejection"))
                    .when(mailService).sendEmailVerificationOtp(anyString(), anyString());

            // Force the guard down through a registered address...
            // (resend path also sends, so trip it directly)
            EmailVerificationOtp row = verificationOtpRepository
                    .findByUserId(userIdOf(email)).stream()
                    .filter(r -> r.getUsedAt() == null).findFirst().orElseThrow();
            jdbcTemplate.update("update email_verification_otps set created_at = ? where id = ?",
                    Timestamp.valueOf(LocalDateTime.now().minusMinutes(2)), row.getId());
            mockMvc.perform(post("/api/v1/auth/resend-verification-otp")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + email + "\"}"))
                    .andExpect(status().isServiceUnavailable());

            // ...then an unknown address gets the identical 503.
            mockMvc.perform(post("/api/v1/auth/resend-verification-otp")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + uniqueEmail() + "\"}"))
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
    void tc23b_legacyRowWithoutColumn_readsVerified() {        String email = uniqueEmail();
        // A row as the DDL default backfills it: the new column is omitted,
        // so only the database default can supply the value.
        jdbcTemplate.update(
                "insert into users (email, password_hash, full_name, status, created_at, updated_at)"
                        + " values (?,?,?,?,?,?)",
                email, passwordEncoder.encode(PASSWORD), "Legacy User", "ACTIVE",
                Timestamp.valueOf(LocalDateTime.now()), Timestamp.valueOf(LocalDateTime.now()));

        User legacy = userRepository.findByEmail(email).orElseThrow();
        assertThat(legacy.isEmailVerified()).isTrue();
        assertThat(login(email, PASSWORD).getAccessToken()).isNotBlank();
    }

    @Test
    void verifyVsResend_concurrent_safeFinalState() throws Exception {
        String email = uniqueEmail();
        String otp = register(email);
        Long userId = userIdOf(email);
        Long otp1Id = verificationOtpRepository.findByUserId(userId).stream()
                .filter(r -> r.getUsedAt() == null)
                .findFirst().orElseThrow().getId();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> verifyUnexpected = new AtomicReference<>();
        AtomicReference<Throwable> resendUnexpected = new AtomicReference<>();
        AtomicReference<Boolean> verifyOk = new AtomicReference<>(false);
        try {
            Future<?> verifyJob = pool.submit(() -> {
                try {
                    start.await();
                    com.company.project.module.auth.dto.request.VerifyEmailRequest verify =
                            new com.company.project.module.auth.dto.request.VerifyEmailRequest();
                    verify.setEmail(email);
                    verify.setOtp(otp);
                    authService.verifyEmail(verify);
                    verifyOk.set(true);
                } catch (com.company.project.common.exception.BadRequestException e) {
                    verifyOk.set(false); // lost to supersede: benign, asserted below
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Throwable e) {
                    verifyUnexpected.set(e);
                }
            });
            Future<?> resendJob = pool.submit(() -> {
                try {
                    start.await();
                    com.company.project.module.auth.dto.request.ResendVerificationOtpRequest resend =
                            new com.company.project.module.auth.dto.request.ResendVerificationOtpRequest();
                    resend.setEmail(email);
                    authService.resendVerificationOtp(resend);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Throwable e) {
                    resendUnexpected.set(e);
                }
            });
            start.countDown();
            verifyJob.get(30, TimeUnit.SECONDS);
            resendJob.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        // No deadlock, no 500: both sides finished on expected paths.
        assertThat(verifyUnexpected.get()).isNull();
        assertThat(resendUnexpected.get()).isNull();
        // At most one mail ever leaves for a single resend call.
        verify(mailService, atMostOnce()).sendEmailVerificationOtp(anyString(), anyString());

        User user = userRepository.findByEmail(email).orElseThrow();
        EmailVerificationOtp row1 = verificationOtpRepository.findByUserId(userId).stream()
                .filter(r -> r.getId().equals(otp1Id)).findFirst().orElseThrow();
        if (user.isEmailVerified()) {
            // Whoever consumed the code, it is consumed.
            assertThat(row1.getUsedAt()).isNotNull();
        } else {
            // Verify lost to supersede: the resend must then have delivered.
            verify(mailService, times(1)).sendEmailVerificationOtp(anyString(), anyString());
        }
    }

    @Test
    void doubleResend_concurrent_singleMail_singleLiveOtp() throws Exception {
        String email = uniqueEmail();
        register(email);
        Long userId = userIdOf(email);
        Long otp1Id = verificationOtpRepository.findByUserId(userId).stream()
                .filter(r -> r.getUsedAt() == null)
                .findFirst().orElseThrow().getId();
        // Age the only code past the cooldown: without the re-read fix, both
        // racers would see it as resendable and each mint + mail a successor.
        jdbcTemplate.update("update email_verification_otps set created_at = ? where id = ?",
                Timestamp.valueOf(LocalDateTime.now().minusMinutes(2)), otp1Id);
        Mockito.reset(mailService);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> firstError = new AtomicReference<>();
        AtomicReference<Throwable> secondError = new AtomicReference<>();
        try {
            Future<?> first = pool.submit(() -> {
                try {
                    start.await();
                    com.company.project.module.auth.dto.request.ResendVerificationOtpRequest resend =
                            new com.company.project.module.auth.dto.request.ResendVerificationOtpRequest();
                    resend.setEmail(email);
                    authService.resendVerificationOtp(resend);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Throwable e) {
                    firstError.set(e);
                }
            });
            Future<?> second = pool.submit(() -> {
                try {
                    start.await();
                    com.company.project.module.auth.dto.request.ResendVerificationOtpRequest resend =
                            new com.company.project.module.auth.dto.request.ResendVerificationOtpRequest();
                    resend.setEmail(email);
                    authService.resendVerificationOtp(resend);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Throwable e) {
                    secondError.set(e);
                }
            });
            start.countDown();
            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        // No deadlock, no 500: resend answers 200-or-silent either way.
        assertThat(firstError.get()).isNull();
        assertThat(secondError.get()).isNull();
        // Exactly one successor mailed...
        verify(mailService, times(1)).sendEmailVerificationOtp(anyString(), anyString());
        // ...exactly one live code in the database, and the original is dead.
        List<EmailVerificationOtp> rows = verificationOtpRepository.findByUserId(userId);
        assertThat(rows).hasSize(2);
        assertThat(rows.stream().filter(r -> r.getUsedAt() == null)).hasSize(1);
        assertThat(rows.stream().filter(r -> r.getId().equals(otp1Id)).findFirst()
                .orElseThrow().getUsedAt()).isNotNull();
        assertThat(userRepository.findByEmail(email).orElseThrow().isEmailVerified()).isFalse();
    }
}

