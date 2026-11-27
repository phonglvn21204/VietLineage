package com.company.project.module.auth.controller;

import com.company.project.common.exception.UnauthorizedException;
import com.company.project.common.security.JwtTokenProvider;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.dto.request.LoginRequest;
import com.company.project.module.auth.dto.request.RefreshRequest;
import com.company.project.module.auth.dto.request.VerifyEmailRequest;
import com.company.project.module.auth.dto.response.LoginResponse;
import com.company.project.module.auth.entity.RefreshToken;
import com.company.project.module.auth.repository.RefreshTokenRepository;
import com.company.project.module.auth.service.AuthService;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Task 8.1: refresh-token families + reuse detection + family revocation.
 * HTTP behavior goes through the real SecurityFilterChain (MockMvc);
 * TC13 drives two racing rotations on worker threads. Tests use unique
 * emails (no rollback) so threads and follow-up reads see committed rows.
 */
@SpringBootTest
@AutoConfigureMockMvc
class RefreshTokenFamilyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private MailService mailService;

    private String uniqueEmail() {
        return "fam-" + UUID.randomUUID() + "@x.com";
    }

    private LoginResponse registerAndLogin(String email) {
        CreateUserRequest register = new CreateUserRequest();
        register.setEmail(email);
        register.setPassword("Password1");
        register.setFullName("Fam User");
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

    private Long userIdOf(String email) {
        return userRepository.findByEmail(email).orElseThrow().getId();
    }

    private static String sha256Hex(String value) throws Exception {
        return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    private RefreshToken rowByHash(Long userId, String token) throws Exception {
        String hash = sha256Hex(token);
        return refreshTokenRepository.findByUserId(userId).stream()
                .filter(row -> row.getTokenHash().equals(hash))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no row for token hash"));
    }

    private List<RefreshToken> liveRows(Long userId) {
        return refreshTokenRepository.findByUserId(userId).stream()
                .filter(row -> row.getRevokedAt() == null)
                .toList();
    }

    private String refreshOverHttp(String token) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + token + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void tc01_login_createsFamilyPerSession() {
        String email = uniqueEmail();
        LoginResponse first = registerAndLogin(email);
        LoginResponse second = loginAgain(email);

        Long userId = userIdOf(email);
        String fam1 = findFamilyOf(userId, first.getRefreshToken());
        String fam2 = findFamilyOf(userId, second.getRefreshToken());
        assertThat(fam1).isNotBlank();
        assertThat(fam2).isNotBlank().isNotEqualTo(fam1);
    }

    private LoginResponse loginAgain(String email) {
        LoginRequest login = new LoginRequest();
        login.setEmail(email);
        login.setPassword("Password1");
        return authService.login(login);
    }

    private String findFamilyOf(Long userId, String token) {
        String hash = sneakyHash(token);
        return refreshTokenRepository.findByUserId(userId).stream()
                .filter(row -> row.getTokenHash().equals(hash))
                .findFirst().orElseThrow().getFamilyId();
    }

    private static String sneakyHash(String token) {
        try {
            return sha256Hex(token);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void tc02_refresh_inheritsFamilyAndLinksPredecessor() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);
        Long userId = userIdOf(email);

        String second = extractRefresh(refreshOverHttp(login.getRefreshToken()));

        RefreshToken first = rowByHash(userId, login.getRefreshToken());
        RefreshToken next = rowByHash(userId, second);
        assertThat(next.getFamilyId()).isEqualTo(first.getFamilyId());
        assertThat(first.getReplacedByTokenHash()).isEqualTo(sha256Hex(second));
        assertThat(first.getRevokedAt()).isNotNull();
        assertThat(next.getRevokedAt()).isNull();
    }

    private String extractRefresh(String body) throws Exception {
        return objectMapper.readTree(body).path("data").path("refreshToken").asText();
    }

    @Test
    void tc03_rotatedToken_rejected() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);
        refreshOverHttp(login.getRefreshToken());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + login.getRefreshToken() + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid refresh token"));
    }

    @Test
    void tc04_reuseRotated_401() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);
        extractRefresh(refreshOverHttp(login.getRefreshToken()));

        // R1 was consumed by rotation: presenting it again is reuse -> 401.
        // (That the kill also lands on the successor is proven by tc05/tc14;
        // here only the HTTP contract matters.)
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + login.getRefreshToken() + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid refresh token"));
    }

    @Test
    void tc05_reuseOldest_killsLiveSuccessor() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);
        String second = extractRefresh(refreshOverHttp(login.getRefreshToken()));
        String third = extractRefresh(refreshOverHttp(second));
        Long userId = userIdOf(email);

        // Reuse R1 after R1 -> R2 -> R3: the live R3 must die.
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + login.getRefreshToken() + "\"}"))
                .andExpect(status().isUnauthorized());

        assertThat(rowByHash(userId, third).getRevokedAt()).isNotNull();
        assertThatThrownBy(() -> authService.refresh(refreshRequest(third)))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void tc06_killedFamily_leavesOtherFamilyAlone() throws Exception {
        String email = uniqueEmail();
        LoginResponse deviceA = registerAndLogin(email);
        LoginResponse deviceB = loginAgain(email);
        Long userId = userIdOf(email);
        String familyB = findFamilyOf(userId, deviceB.getRefreshToken());
        assertThat(findFamilyOf(userId, deviceA.getRefreshToken())).isNotEqualTo(familyB);

        // Rotate A once, then reuse the consumed token: family A dies.
        extractRefresh(refreshOverHttp(deviceA.getRefreshToken()));
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + deviceA.getRefreshToken() + "\"}"))
                .andExpect(status().isUnauthorized());

        // Family B is untouched and still usable.
        assertThat(liveRows(userId).stream()
                .allMatch(row -> row.getFamilyId().equals(familyB))).isTrue();
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + deviceB.getRefreshToken() + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void tc07_twoLogins_independentFamilies() throws Exception {
        String email = uniqueEmail();
        LoginResponse first = registerAndLogin(email);
        LoginResponse second = loginAgain(email);
        Long userId = userIdOf(email);

        assertThat(findFamilyOf(userId, first.getRefreshToken()))
                .isNotEqualTo(findFamilyOf(userId, second.getRefreshToken()));
        // Both sessions stay usable independently.
        refreshOverHttp(first.getRefreshToken());
        refreshOverHttp(second.getRefreshToken());
    }

    @Test
    void tc08_wrongSignature_noFamilyKill() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);
        Long userId = userIdOf(email);

        JwtTokenProvider foreign = new JwtTokenProvider(
                "foreign-secret-min-32-chars-xxxxxxxxxx", 900000L, 604800000L);
        String forged = foreign.generateRefreshToken(userId);

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + forged + "\"}"))
                .andExpect(status().isUnauthorized());

        assertThat(liveRows(userId)).hasSize(1);
    }

    @Test
    void tc09_unknownHash_noFamilyKill() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);
        Long userId = userIdOf(email);

        String ghost = jwtTokenProvider.generateRefreshToken(999999999L);
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + ghost + "\"}"))
                .andExpect(status().isUnauthorized());

        assertThat(liveRows(userId)).hasSize(1);
        refreshOverHttp(login.getRefreshToken());
    }

    @Test
    void tc10_logoutThenReuse_plain401_noKill() throws Exception {
        String email = uniqueEmail();
        LoginResponse deviceA = registerAndLogin(email);
        LoginResponse deviceB = loginAgain(email);
        Long userId = userIdOf(email);

        mockMvc.perform(post("/api/v1/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + deviceA.getRefreshToken() + "\"}"))
                .andExpect(status().isOk());

        // Logged-out token was never rotated: plain 401, no family kill.
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + deviceA.getRefreshToken() + "\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + deviceB.getRefreshToken() + "\"}"))
                .andExpect(status().isOk());
        assertThat(liveRows(userId)).hasSize(1);
    }

    @Test
    void tc11_changePassword_revokesAllFamilies() throws Exception {
        String email = uniqueEmail();
        LoginResponse first = registerAndLogin(email);
        LoginResponse second = loginAgain(email);
        Long userId = userIdOf(email);

        com.company.project.module.auth.dto.request.ChangePasswordRequest change =
                new com.company.project.module.auth.dto.request.ChangePasswordRequest();
        change.setCurrentPassword("Password1");
        change.setNewPassword("Password2");
        // changePassword is exercised through HTTP to keep the chain real.
        mockMvc.perform(put("/api/v1/users/me/password")
                        .header("Authorization", "Bearer " + first.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Password1\",\"newPassword\":\"Password2\"}"))
                .andExpect(status().isOk());

        assertThat(refreshTokenRepository.findByUserId(userId))
                .allMatch(row -> row.getRevokedAt() != null);
        assertThatThrownBy(() -> authService.refresh(refreshRequest(first.getRefreshToken())))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> authService.refresh(refreshRequest(second.getRefreshToken())))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void tc12_resetPassword_revokesAllFamilies() throws Exception {
        String email = uniqueEmail();
        register(email, "Password1");
        LoginResponse first = login(email, "Password1");
        LoginResponse second = login(email, "Password1");
        Long userId = userIdOf(email);

        com.company.project.module.auth.dto.request.ForgotPasswordRequest forgot =
                new com.company.project.module.auth.dto.request.ForgotPasswordRequest();
        forgot.setEmail(email);
        authService.forgotPassword(forgot);
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService).sendPasswordResetOtp(anyString(), otpCaptor.capture());

        com.company.project.module.auth.dto.request.VerifyResetOtpRequest verifyReq =
                new com.company.project.module.auth.dto.request.VerifyResetOtpRequest();
        verifyReq.setEmail(email);
        verifyReq.setOtp(otpCaptor.getValue());
        String resetToken = authService.verifyResetOtp(verifyReq).getResetToken();

        com.company.project.module.auth.dto.request.ResetPasswordRequest reset =
                new com.company.project.module.auth.dto.request.ResetPasswordRequest();
        reset.setResetToken(resetToken);
        reset.setNewPassword("Password2");
        authService.resetPassword(reset);

        assertThat(refreshTokenRepository.findByUserId(userId))
                .allMatch(row -> row.getRevokedAt() != null);
        assertThatThrownBy(() -> authService.refresh(refreshRequest(first.getRefreshToken())))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> authService.refresh(refreshRequest(second.getRefreshToken())))
                .isInstanceOf(UnauthorizedException.class);
    }

    private LoginResponse login(String email, String password) {
        LoginRequest login = new LoginRequest();
        login.setEmail(email);
        login.setPassword(password);
        return authService.login(login);
    }

    private void register(String email, String password) {
        CreateUserRequest register = new CreateUserRequest();
        register.setEmail(email);
        register.setPassword(password);
        register.setFullName("Fam User");
        authService.register(register);
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService, atLeastOnce()).sendEmailVerificationOtp(anyString(), otpCaptor.capture());
        VerifyEmailRequest verify = new VerifyEmailRequest();
        verify.setEmail(email);
        verify.setOtp(otpCaptor.getValue());
        authService.verifyEmail(verify);
        Mockito.reset(mailService);
    }

    @Test
    void tc13_concurrentSameToken_singleSuccessor() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);
        Long userId = userIdOf(email);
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
            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(success.get()).isEqualTo(1);
        assertThat(rejected.get()).isEqualTo(1);
        // Exactly one successor was ever minted: no forked branch.
        List<RefreshToken> rows = refreshTokenRepository.findByUserId(userId);
        assertThat(rows).hasSize(2);
        // Strict replay policy: the loser's reuse is indistinguishable from
        // theft, so the family ends with nothing usable — the client must
        // log in again instead of forking a second live branch.
        assertThat(rows.stream().filter(row -> row.getRevokedAt() == null)).isEmpty();
    }

    @Test
    void tc14_reuseKill_committedDespite401() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);
        Long userId = userIdOf(email);
        String second = extractRefresh(refreshOverHttp(login.getRefreshToken()));

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + login.getRefreshToken() + "\"}"))
                .andExpect(status().isUnauthorized());

        // The 401 did NOT roll the kill back: read it fresh from the DB.
        assertThat(rowByHash(userId, second).getRevokedAt()).isNotNull();
        assertThat(liveRows(userId)).isEmpty();
    }

    @Test
    void tc15_otherUser_unaffectedByForeignReuse() throws Exception {
        String emailA = uniqueEmail();
        String emailB = uniqueEmail();
        LoginResponse loginA = registerAndLogin(emailA);
        LoginResponse loginB = registerAndLogin(emailB);

        String secondA = extractRefresh(refreshOverHttp(loginA.getRefreshToken()));
        assertThat(secondA).isNotBlank();
        // Reuse on A kills A's family...
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + loginA.getRefreshToken() + "\"}"))
                .andExpect(status().isUnauthorized());

        // ...while B's session survives untouched.
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + loginB.getRefreshToken() + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void tc16_httpOnlyCookie_loginRefreshAndLogout() throws Exception {
        String email = uniqueEmail();
        registerAndLogin(email);

        var loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Password1\"}"))
                .andExpect(status().isOk())
                .andReturn();

        Cookie loginCookie = loginResult.getResponse().getCookie("vl_refresh_token");
        assertThat(loginCookie).isNotNull();
        assertThat(loginCookie.isHttpOnly()).isTrue();
        assertThat(loginCookie.getPath()).isEqualTo("/api/v1/auth");

        var refreshResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(loginCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andReturn();

        Cookie rotatedCookie = refreshResult.getResponse().getCookie("vl_refresh_token");
        assertThat(rotatedCookie).isNotNull();
        assertThat(rotatedCookie.isHttpOnly()).isTrue();
        assertThat(rotatedCookie.getValue()).isNotBlank().isNotEqualTo(loginCookie.getValue());

        var logoutResult = mockMvc.perform(post("/api/v1/auth/logout")
                        .cookie(rotatedCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andReturn();

        Cookie clearedCookie = logoutResult.getResponse().getCookie("vl_refresh_token");
        assertThat(clearedCookie).isNotNull();
        assertThat(clearedCookie.getMaxAge()).isZero();

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(rotatedCookie))
                .andExpect(status().isUnauthorized());
    }
}

