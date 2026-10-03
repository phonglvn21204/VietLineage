package com.company.project.module.auth.service.impl;

import com.company.project.common.exception.UnauthorizedException;
import com.company.project.common.security.JwtTokenProvider;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.dto.request.LoginRequest;
import com.company.project.module.auth.dto.request.RefreshRequest;
import com.company.project.module.auth.dto.request.VerifyEmailRequest;
import com.company.project.module.auth.dto.response.LoginResponse;
import com.company.project.module.auth.dto.response.RefreshResponse;
import com.company.project.module.auth.entity.RefreshToken;
import com.company.project.module.auth.repository.RefreshTokenRepository;
import com.company.project.module.auth.service.AuthService;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

/**
 * Refresh rotation against real H2 + real JWT crypto. Tests use unique
 * emails (no rollback) so worker threads see committed rows.
 */
@SpringBootTest
class AuthRefreshIntegrationTest {

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockBean
    private MailService mailService;

    private String uniqueEmail() {
        return "rt-" + UUID.randomUUID() + "@x.com";
    }

    private LoginResponse registerAndLogin(String email) {
        CreateUserRequest register = new CreateUserRequest();
        register.setEmail(email);
        register.setPassword("Password1");
        register.setFullName("RT User");
        authService.register(register);
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService, atLeastOnce()).sendEmailVerificationOtp(anyString(), otpCaptor.capture());
        VerifyEmailRequest verify = new VerifyEmailRequest();
        verify.setEmail(email);
        verify.setOtp(otpCaptor.getValue());
        authService.verifyEmail(verify);
        Mockito.reset(mailService);
        LoginRequest login = new LoginRequest();
        login.setEmail(email);
        login.setPassword("Password1");
        return authService.login(login);
    }

    private RefreshRequest refreshRequest(String token) {
        RefreshRequest request = new RefreshRequest();
        request.setRefreshToken(token);
        return request;
    }

    private static String sha256Hex(String value) throws Exception {
        return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    private RefreshToken rowForUser(Long userId) {
        List<RefreshToken> rows = refreshTokenRepository.findByUserId(userId);
        return rows.stream().findFirst().orElseThrow(() -> new AssertionError("no refresh row"));
    }

    @Test
    void login_returnsBothTokens_andDbStoresHashOnly() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);

        assertThat(login.getAccessToken()).isNotBlank();
        assertThat(login.getRefreshToken()).isNotBlank()
                .isNotEqualTo(login.getAccessToken());
        assertThat(login.getExpiresIn()).isEqualTo(900L);

        Long userId = userRepository.findByEmail(email).orElseThrow().getId();
        RefreshToken row = rowForUser(userId);
        assertThat(row.getTokenHash())
                .isEqualTo(sha256Hex(login.getRefreshToken()))
                .isNotEqualTo(login.getRefreshToken());
        assertThat(row.getJti()).isNotBlank();
        assertThat(row.getRevokedAt()).isNull();
    }

    @Test
    void login_persistsRefreshRowMatchingIssuedJwt() {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);

        Long userId = userRepository.findByEmail(email).orElseThrow().getId();
        var claims = jwtTokenProvider.parseToken(login.getRefreshToken());
        RefreshToken row = rowForUser(userId);
        assertThat(row.getJti()).isEqualTo(claims.getId());
        assertThat(row.getExpiresAt()).isEqualTo(claims.getExpiration().toInstant());
        assertThat(rowForUser(userId).getTokenHash()).hasSize(64);
    }

    @Test
    void refresh_valid_rotatesAndRejectsOld() {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);

        RefreshResponse refreshed = authService.refresh(refreshRequest(login.getRefreshToken()));

        // Access tokens are deterministic per second (same iat/exp may repeat);
        // rotation guarantee lives on the refresh token (random jti).
        assertThat(refreshed.getAccessToken()).isNotBlank();
        assertThat(refreshed.getRefreshToken()).isNotBlank().isNotEqualTo(login.getRefreshToken());
        assertThat(refreshed.getTokenType()).isEqualTo("Bearer");
        assertThat(refreshed.getExpiresIn()).isEqualTo(900L);

        assertThatThrownBy(() -> authService.refresh(refreshRequest(login.getRefreshToken())))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void refresh_withAccessToken_rejected() {
        LoginResponse login = registerAndLogin(uniqueEmail());

        assertThatThrownBy(() -> authService.refresh(refreshRequest(login.getAccessToken())))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void refresh_tamperedSignature_rejected() {
        LoginResponse login = registerAndLogin(uniqueEmail());
        String tampered = login.getRefreshToken().substring(0, login.getRefreshToken().length() - 1) + "x";

        assertThatThrownBy(() -> authService.refresh(refreshRequest(tampered)))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void refresh_expiredRow_rejected() {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);
        Long userId = userRepository.findByEmail(email).orElseThrow().getId();
        RefreshToken row = rowForUser(userId);
        row.setExpiresAt(Instant.now().minusSeconds(60));
        refreshTokenRepository.saveAndFlush(row);

        assertThatThrownBy(() -> authService.refresh(refreshRequest(login.getRefreshToken())))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void refresh_inactiveUser_rejected() {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);
        User user = userRepository.findByEmail(email).orElseThrow();
        user.setStatus(UserStatus.INACTIVE);
        userRepository.saveAndFlush(user);

        assertThatThrownBy(() -> authService.refresh(refreshRequest(login.getRefreshToken())))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void refresh_concurrentReuse_singleWinner() throws Exception {
        LoginResponse login = registerAndLogin(uniqueEmail());
        String token = login.getRefreshToken();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        try {
            Future<?> first = pool.submit(() -> {
                try {
                    start.await();
                    authService.refresh(refreshRequest(token));
                    success.incrementAndGet();
                } catch (UnauthorizedException e) {
                    rejected.incrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            Future<?> second = pool.submit(() -> {
                try {
                    start.await();
                    authService.refresh(refreshRequest(token));
                    success.incrementAndGet();
                } catch (UnauthorizedException e) {
                    rejected.incrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            start.countDown();
            first.get();
            second.get();
        } finally {
            pool.shutdownNow();
        }

        assertThat(success.get()).isEqualTo(1);
        assertThat(rejected.get()).isEqualTo(1);
    }

    @Test
    void logout_success_thenRefreshRejected() {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);

        authService.logout(refreshRequest(login.getRefreshToken()));

        Long userId = userRepository.findByEmail(email).orElseThrow().getId();
        assertThat(rowForUser(userId).getRevokedAt()).isNotNull();
        assertThatThrownBy(() -> authService.refresh(refreshRequest(login.getRefreshToken())))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void logout_vs_refresh_concurrent_exactlyOneWinner() throws Exception {
        LoginResponse login = registerAndLogin(uniqueEmail());
        String token = login.getRefreshToken();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger winners = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        try {
            Future<?> logoutJob = pool.submit(() -> {
                try {
                    start.await();
                    authService.logout(refreshRequest(token));
                    winners.incrementAndGet();
                } catch (UnauthorizedException e) {
                    rejected.incrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            Future<?> refreshJob = pool.submit(() -> {
                try {
                    start.await();
                    authService.refresh(refreshRequest(token));
                    winners.incrementAndGet();
                } catch (UnauthorizedException e) {
                    rejected.incrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            start.countDown();
            logoutJob.get();
            refreshJob.get();
        } finally {
            pool.shutdownNow();
        }

        assertThat(winners.get()).isEqualTo(1);
        assertThat(rejected.get()).isEqualTo(1);
        assertThatThrownBy(() -> authService.refresh(refreshRequest(token)))
                .isInstanceOf(UnauthorizedException.class);
    }
}

