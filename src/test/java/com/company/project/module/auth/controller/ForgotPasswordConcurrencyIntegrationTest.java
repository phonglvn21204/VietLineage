package com.company.project.module.auth.controller;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.TooManyRequestsException;
import com.company.project.common.exception.UnauthorizedException;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.dto.request.ForgotPasswordRequest;
import com.company.project.module.auth.dto.request.LoginRequest;
import com.company.project.module.auth.dto.request.ResetPasswordRequest;
import com.company.project.module.auth.dto.request.VerifyEmailRequest;
import com.company.project.module.auth.dto.request.VerifyResetOtpRequest;
import com.company.project.module.auth.dto.response.LoginResponse;
import com.company.project.module.auth.entity.PasswordResetOtp;
import com.company.project.module.auth.repository.PasswordResetOtpRepository;
import com.company.project.module.auth.repository.PasswordResetTokenRepository;
import com.company.project.module.auth.repository.RefreshTokenRepository;
import com.company.project.module.auth.service.AuthService;
import com.company.project.module.auth.service.ForgotPasswordRateLimiter;
import com.company.project.module.auth.service.MailQueueOutageGuard;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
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
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Task 9.1: forgot-password concurrency hardening.
 *
 * <p>High global limit (1000/min) so the per-test racing threads never trip
 * the JVM-global guard — TC12 covers the guard itself on an isolated
 * instance plus the pre-existing {@code ForgotPasswordGlobalLimitTest}.
 * Every test uses a unique email so rows committed by one test never leak
 * into another.
 */
@SpringBootTest(properties = "app.password-reset.global-per-minute=1000")
@AutoConfigureMockMvc
class ForgotPasswordConcurrencyIntegrationTest {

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
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MailQueueOutageGuard mailQueueOutageGuard;

    @MockBean
    private MailService mailService;

    @BeforeEach
    void resetGuards() {
        mailQueueOutageGuard.markUp();
        Mockito.reset(mailService);
    }

    private String uniqueEmail() {
        return "fp91-" + UUID.randomUUID() + "@x.com";
    }

    private void register(String email, String password) {
        CreateUserRequest register = new CreateUserRequest();
        register.setEmail(email);
        register.setPassword(password);
        register.setFullName("Fp91 User");
        authService.register(register);
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService, atLeastOnce()).sendEmailVerificationOtp(anyString(), otpCaptor.capture());
        VerifyEmailRequest verify = new VerifyEmailRequest();
        verify.setEmail(email);
        verify.setOtp(otpCaptor.getValue());
        authService.verifyEmail(verify);
        Mockito.reset(mailService);
    }

    private void forgot(String email) {
        ForgotPasswordRequest req = new ForgotPasswordRequest();
        req.setEmail(email);
        authService.forgotPassword(req);
    }

    private Long userIdOf(String email) {
        return userRepository.findByEmail(email).orElseThrow().getId();
    }

    private List<PasswordResetOtp> allOtps(Long userId) {
        return otpRepository.findByUserId(userId);
    }

    private List<PasswordResetOtp> liveOtps(Long userId) {
        return allOtps(userId).stream()
                .filter(row -> row.getUsedAt() == null)
                .toList();
    }

    private void agePastCooldown(Long otpId) {
        jdbcTemplate.update("update password_reset_otps set created_at = ? where id = ?",
                Timestamp.valueOf(LocalDateTime.now().minusMinutes(2)), otpId);
    }

    private String forgotAndCaptureOtp(String email) {
        forgot(email);
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService, times(1)).sendPasswordResetOtp(anyString(), otpCaptor.capture());
        Mockito.reset(mailService);
        return otpCaptor.getValue();
    }

    // TC01: two concurrent forbids on the same email -> at most one mail.
    @Test
    void tc01_doubleForgot_sameEmail_singleMail() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        Long userId = userIdOf(email);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> firstError = new AtomicReference<>();
        AtomicReference<Throwable> secondError = new AtomicReference<>();
        try {
            Future<?> first = pool.submit(() -> {
                try {
                    start.await();
                    forgot(email);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Throwable e) {
                    firstError.set(e);
                }
            });
            Future<?> second = pool.submit(() -> {
                try {
                    start.await();
                    forgot(email);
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

        assertThat(firstError.get()).isNull();
        assertThat(secondError.get()).isNull();
        verify(mailService, times(1)).sendPasswordResetOtp(anyString(), anyString());
        assertThat(liveOtps(userId)).hasSize(1);
        assertThat(allOtps(userId)).hasSize(1);
    }

    // TC02: two concurrent forbids -> exactly one valid new OTP.
    @Test
    void tc02_doubleForgot_singleValidOtp() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        // Seed one aged code so the race has an old row to supersede.
        String seed = forgotAndCaptureOtp(email);
        assertThat(seed).matches("[0-9]{6}");
        Long userId = userIdOf(email);
        Long seedId = liveOtps(userId).get(0).getId();
        agePastCooldown(seedId);
        Mockito.reset(mailService);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> firstError = new AtomicReference<>();
        AtomicReference<Throwable> secondError = new AtomicReference<>();
        try {
            Future<?> first = pool.submit(() -> {
                try {
                    start.await();
                    forgot(email);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Throwable e) {
                    firstError.set(e);
                }
            });
            Future<?> second = pool.submit(() -> {
                try {
                    start.await();
                    forgot(email);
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

        assertThat(firstError.get()).isNull();
        assertThat(secondError.get()).isNull();
        // Exactly one successor mailed...
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService, times(1)).sendPasswordResetOtp(anyString(), otpCaptor.capture());
        String winnerOtp = otpCaptor.getValue();
        assertThat(winnerOtp).matches("[0-9]{6}");
        // ...exactly one live code, seed dead, total rows = seed + winner.
        List<PasswordResetOtp> rows = allOtps(userId);
        assertThat(rows).hasSize(2);
        assertThat(liveOtps(userId)).hasSize(1);
        assertThat(rows.stream().filter(r -> r.getId().equals(seedId)).findFirst()
                .orElseThrow().getUsedAt()).isNotNull();
        // Winner code verifies, seed does not resurrect.
        VerifyResetOtpRequest verifyWinner = new VerifyResetOtpRequest();
        verifyWinner.setEmail(email);
        verifyWinner.setOtp(winnerOtp);
        assertThat(authService.verifyResetOtp(verifyWinner).getResetToken()).isNotBlank();
    }

    // TC03: concurrent forbids on different emails do not block each other.
    @Test
    void tc03_doubleForgot_differentEmails_bothDelivered() throws Exception {
        String emailA = uniqueEmail();
        String emailB = uniqueEmail();
        register(emailA, PASSWORD);
        register(emailB, PASSWORD);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> errorA = new AtomicReference<>();
        AtomicReference<Throwable> errorB = new AtomicReference<>();
        try {
            Future<?> jobA = pool.submit(() -> {
                try {
                    start.await();
                    forgot(emailA);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Throwable e) {
                    errorA.set(e);
                }
            });
            Future<?> jobB = pool.submit(() -> {
                try {
                    start.await();
                    forgot(emailB);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Throwable e) {
                    errorB.set(e);
                }
            });
            start.countDown();
            jobA.get(30, TimeUnit.SECONDS);
            jobB.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(errorA.get()).isNull();
        assertThat(errorB.get()).isNull();
        verify(mailService, times(2)).sendPasswordResetOtp(anyString(), anyString());
        assertThat(liveOtps(userIdOf(emailA))).hasSize(1);
        assertThat(liveOtps(userIdOf(emailB))).hasSize(1);
    }

    // TC04: second forgot inside the 60s cooldown sends nothing.
    @Test
    void tc04_forgotInCooldown_noExtraMail() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        forgotAndCaptureOtp(email);

        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value(PUBLIC_MESSAGE));
        verify(mailService, never()).sendPasswordResetOtp(anyString(), anyString());

        Long userId = userIdOf(email);
        assertThat(allOtps(userId)).hasSize(1);
        assertThat(liveOtps(userId)).hasSize(1);
    }

    // TC05: over the 5/hour cap sends nothing.
    @Test
    void tc05_forgotOverHourlyCap_noExtraMail() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        User user = userRepository.findByEmail(email).orElseThrow();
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
        Mockito.reset(mailService);

        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value(PUBLIC_MESSAGE));
        verify(mailService, never()).sendPasswordResetOtp(anyString(), anyString());
    }

    // TC06: forgot racing a correct verify -> no deadlock, consistent end state.
    @Test
    void tc06_forgotVsVerifyCorrect_noDeadlock_consistent() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String otp = forgotAndCaptureOtp(email);
        Long userId = userIdOf(email);
        Long otpId = liveOtps(userId).get(0).getId();
        agePastCooldown(otpId);
        Mockito.reset(mailService);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> verifyUnexpected = new AtomicReference<>();
        AtomicReference<Throwable> forgotUnexpected = new AtomicReference<>();
        AtomicReference<Boolean> verifyOk = new AtomicReference<>(false);
        AtomicReference<String> resetToken = new AtomicReference<>();
        try {
            Future<?> verifyJob = pool.submit(() -> {
                try {
                    start.await();
                    VerifyResetOtpRequest verify = new VerifyResetOtpRequest();
                    verify.setEmail(email);
                    verify.setOtp(otp);
                    resetToken.set(authService.verifyResetOtp(verify).getResetToken());
                    verifyOk.set(true);
                } catch (BadRequestException e) {
                    verifyOk.set(false); // lost to supersede: benign
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Throwable e) {
                    verifyUnexpected.set(e);
                }
            });
            Future<?> forgotJob = pool.submit(() -> {
                try {
                    start.await();
                    forgot(email);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Throwable e) {
                    forgotUnexpected.set(e);
                }
            });
            start.countDown();
            verifyJob.get(30, TimeUnit.SECONDS);
            forgotJob.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(verifyUnexpected.get()).isNull();
        assertThat(forgotUnexpected.get()).isNull();
        // Forgot always proceeds after the ageing above, whatever the order.
        verify(mailService, times(1)).sendPasswordResetOtp(anyString(), anyString());
        // Seed row is dead in both orders (consumed or superseded).
        assertThat(allOtps(userId).stream()
                .filter(r -> r.getId().equals(otpId)).findFirst()
                .orElseThrow().getUsedAt()).isNotNull();
        if (verifyOk.get()) {
            assertThat(resetToken.get()).isNotBlank();
            assertThat(resetTokenRepository.findByUserId(userId)).hasSize(1);
        } else {
            assertThat(resetTokenRepository.findByUserId(userId)).isEmpty();
            assertThat(liveOtps(userId)).hasSize(1);
        }
    }

    // TC07: forgot racing a wrong verify -> attempts counter is not lost.
    //
    // Two parts. (a) Sequential proof that supersede preserves attempts: a
    // wrong guess commits attempts=1, then a forgot after the cooldown must
    // keep that 1 on the superseded row (bulk UPDATE touches only usedAt).
    // (b) Concurrent race must finish without deadlock/500 with a consistent
    // end state. H2's SELECT FOR UPDATE does not block like PostgreSQL: a
    // verify arriving mid-supersede can observe no live row and throw without
    // incrementing (nothing to lose), so the race allows sum 0-or-1; on
    // PostgreSQL the waiter sees the successor and increments (sum 1). Both
    // are correct — what must never happen is an increment being overwritten
    // back to 0, which (a) guards deterministically.
    @Test
    void tc07_forgotVsVerifyWrong_attemptsNotLost() throws Exception {
        // (a) Sequential preservation.
        String seqEmail = uniqueEmail();
        register(seqEmail, PASSWORD);
        forgotAndCaptureOtp(seqEmail);
        Long seqUserId = userIdOf(seqEmail);
        VerifyResetOtpRequest seqWrong = new VerifyResetOtpRequest();
        seqWrong.setEmail(seqEmail);
        seqWrong.setOtp("000000");
        try {
            authService.verifyResetOtp(seqWrong);
        } catch (BadRequestException expected) {
        }
        assertThat(allOtps(seqUserId).stream()
                .mapToInt(PasswordResetOtp::getAttempts).sum()).isEqualTo(1);
        Long seqLiveId = liveOtps(seqUserId).get(0).getId();
        agePastCooldown(seqLiveId);
        Mockito.reset(mailService);
        forgot(seqEmail);
        List<PasswordResetOtp> seqRows = allOtps(seqUserId);
        assertThat(seqRows).hasSize(2);
        assertThat(seqRows.stream().filter(r -> r.getId().equals(seqLiveId)).findFirst()
                .orElseThrow().getAttempts()).isEqualTo(1);
        assertThat(liveOtps(seqUserId)).hasSize(1);

        // (b) Concurrent race.
        String email = uniqueEmail();
        register(email, PASSWORD);
        forgotAndCaptureOtp(email);
        Long userId = userIdOf(email);
        Long seedId = liveOtps(userId).get(0).getId();
        agePastCooldown(seedId);
        Mockito.reset(mailService);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> verifyUnexpected = new AtomicReference<>();
        AtomicReference<Throwable> forgotUnexpected = new AtomicReference<>();
        try {
            Future<?> verifyJob = pool.submit(() -> {
                try {
                    start.await();
                    VerifyResetOtpRequest verify = new VerifyResetOtpRequest();
                    verify.setEmail(email);
                    verify.setOtp("000000");
                    authService.verifyResetOtp(verify);
                } catch (BadRequestException e) {
                    // expected in every outcome (wrong code, or no live row
                    // mid-supersede on H2 — nothing to count then)
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Throwable e) {
                    verifyUnexpected.set(e);
                }
            });
            Future<?> forgotJob = pool.submit(() -> {
                try {
                    start.await();
                    forgot(email);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Throwable e) {
                    forgotUnexpected.set(e);
                }
            });
            start.countDown();
            verifyJob.get(30, TimeUnit.SECONDS);
            forgotJob.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(verifyUnexpected.get()).isNull();
        assertThat(forgotUnexpected.get()).isNull();
        int totalAttempts = allOtps(userId).stream()
                .mapToInt(PasswordResetOtp::getAttempts).sum();
        assertThat(totalAttempts).isIn(0, 1);
        // No increment was ever overwritten: every row still carries whatever
        // it committed (0 for untouched, at most 1 for the single guess).
        assertThat(allOtps(userId)).allMatch(r -> r.getAttempts() <= 1);
        // Forgot still delivered its successor.
        verify(mailService, times(1)).sendPasswordResetOtp(anyString(), anyString());
        assertThat(liveOtps(userId)).hasSize(1);
        assertThat(seedId).isNotNull();
    }

    // TC08: an older code never comes back after a newer one was issued.
    @Test
    void tc08_oldOtpDeadAfterNewOtp() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String first = forgotAndCaptureOtp(email);
        Long userId = userIdOf(email);
        Long firstId = liveOtps(userId).get(0).getId();
        agePastCooldown(firstId);

        String second = forgotAndCaptureOtp(email);
        assertThat(second).isNotEqualTo(first);

        // Old code is superseded...
        VerifyResetOtpRequest verifyOld = new VerifyResetOtpRequest();
        verifyOld.setEmail(email);
        verifyOld.setOtp(first);
        assertThatThrownBy(() -> authService.verifyResetOtp(verifyOld))
                .isInstanceOf(BadRequestException.class);
        // ...new code works.
        VerifyResetOtpRequest verifyNew = new VerifyResetOtpRequest();
        verifyNew.setEmail(email);
        verifyNew.setOtp(second);
        assertThat(authService.verifyResetOtp(verifyNew).getResetToken()).isNotBlank();
        // And the old code stays dead even after the new one was consumed.
        assertThatThrownBy(() -> authService.verifyResetOtp(verifyOld))
                .isInstanceOf(BadRequestException.class);
        assertThat(liveOtps(userId)).isEmpty();
    }

    // TC09: Queue admission failure rolls back without corrupting the previous code.
    @Test
    void tc09_queueFailure_keepsPreviousOtpConsistent() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        forgotAndCaptureOtp(email);
        Long userId = userIdOf(email);
        Long seedId = liveOtps(userId).get(0).getId();
        agePastCooldown(seedId);
        int rowsBefore = allOtps(userId).size();

        try {
            doThrow(new MailDeliveryException("simulated queue rejection"))
                    .when(mailService).sendPasswordResetOtp(anyString(), anyString());

            ForgotPasswordRequest req = new ForgotPasswordRequest();
            req.setEmail(email);
            assertThatThrownBy(() -> authService.forgotPassword(req))
                    .isInstanceOf(MailDeliveryException.class);

            // Rolled back: no successor row, seed still the only live code.
            assertThat(allOtps(userId)).hasSize(rowsBefore);
            assertThat(liveOtps(userId)).hasSize(1);
            assertThat(liveOtps(userId).get(0).getId()).isEqualTo(seedId);
        } finally {
            Mockito.reset(mailService);
            mailQueueOutageGuard.markUp();
        }

        // Retry after the outage delivers exactly one successor.
        String retryOtp = forgotAndCaptureOtp(email);
        assertThat(retryOtp).matches("[0-9]{6}");
        assertThat(allOtps(userId)).hasSize(rowsBefore + 1);
        assertThat(liveOtps(userId)).hasSize(1);
    }

    // TC10: unknown email still gets the generic 200 and no mail.
    @Test
    void tc10_unknownEmail_genericResponse() throws Exception {
        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + uniqueEmail() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value(PUBLIC_MESSAGE))
                .andExpect(jsonPath("$.data").doesNotExist());
        verify(mailService, never()).sendPasswordResetOtp(anyString(), anyString());
    }

    // TC11: inactive account still gets the generic 200 and no mail.
    @Test
    void tc11_inactiveUser_genericResponse() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        User user = userRepository.findByEmail(email).orElseThrow();
        user.setStatus(UserStatus.INACTIVE);
        userRepository.saveAndFlush(user);
        Mockito.reset(mailService);

        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value(PUBLIC_MESSAGE));
        verify(mailService, never()).sendPasswordResetOtp(anyString(), anyString());
    }

    // TC12: the email-independent global guard still answers 429.
    @Test
    void tc12_globalRateLimit_still429() {
        ForgotPasswordRateLimiter limiter = new ForgotPasswordRateLimiter(3);
        limiter.check();
        limiter.check();
        limiter.check();
        assertThatThrownBy(limiter::check)
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("Too many requests");
    }

    // TC13: the classic forgot -> verify -> reset -> login chain still works.
    @Test
    void tc13_fullResetFlow_stillWorks() {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String otp = forgotAndCaptureOtp(email);

        VerifyResetOtpRequest verify = new VerifyResetOtpRequest();
        verify.setEmail(email);
        verify.setOtp(otp);
        String resetToken = authService.verifyResetOtp(verify).getResetToken();
        assertThat(resetToken).isNotBlank();

        ResetPasswordRequest reset = new ResetPasswordRequest();
        reset.setResetToken(resetToken);
        reset.setNewPassword(NEW_PASSWORD);
        authService.resetPassword(reset);

        LoginRequest login = new LoginRequest();
        login.setEmail(email);
        login.setPassword(NEW_PASSWORD);
        assertThat(authService.login(login).getAccessToken()).isNotBlank();
    }

    // TC14: refresh-token family + reuse detection untouched by the fix.
    @Test
    void tc14_refreshFamily_reuseDetectionUnaffected() {
        String email = uniqueEmail();
        register(email, PASSWORD);
        LoginRequest loginReq = new LoginRequest();
        loginReq.setEmail(email);
        loginReq.setPassword(PASSWORD);
        LoginResponse login = authService.login(loginReq);
        Long userId = userIdOf(email);

        com.company.project.module.auth.dto.request.RefreshRequest refreshReq =
                new com.company.project.module.auth.dto.request.RefreshRequest();
        refreshReq.setRefreshToken(login.getRefreshToken());
        String successor = authService.refresh(refreshReq).getRefreshToken();
        assertThat(successor).isNotBlank();

        // Reuse of the consumed predecessor kills the whole family.
        com.company.project.module.auth.dto.request.RefreshRequest reuse =
                new com.company.project.module.auth.dto.request.RefreshRequest();
        reuse.setRefreshToken(login.getRefreshToken());
        assertThatThrownBy(() -> authService.refresh(reuse))
                .isInstanceOf(UnauthorizedException.class);
        assertThat(refreshTokenRepository.findByUserId(userId))
                .allMatch(row -> row.getRevokedAt() != null);
    }
}

