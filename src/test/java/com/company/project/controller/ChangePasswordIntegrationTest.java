package com.company.project.controller;

import com.company.project.dto.request.ChangePasswordRequest;
import com.company.project.dto.request.CreateUserRequest;
import com.company.project.dto.request.LoginRequest;
import com.company.project.dto.request.RefreshRequest;
import com.company.project.dto.request.VerifyEmailRequest;
import com.company.project.dto.response.LoginResponse;
import com.company.project.entity.RefreshToken;
import com.company.project.entity.User;
import com.company.project.entity.enums.UserStatus;
import com.company.project.exception.UnauthorizedException;
import com.company.project.repository.RefreshTokenRepository;
import com.company.project.repository.UserRepository;
import com.company.project.service.AuthService;
import com.company.project.service.MailService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Task 7: PUT /api/v1/users/me/password.
 * HTTP behavior goes through the real SecurityFilterChain (MockMvc);
 * TC15 drives real transactions + pessimistic locks on two threads.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ChangePasswordIntegrationTest {

    private static final String OLD_PASSWORD = "Password1";
    private static final String NEW_PASSWORD = "Password2";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private MailService mailService;

    private String uniqueEmail() {
        return "pw-" + UUID.randomUUID() + "@x.com";
    }

    private LoginResponse registerAndLogin(String email, String password) {
        CreateUserRequest register = new CreateUserRequest();
        register.setEmail(email);
        register.setPassword(password);
        register.setFullName("Pw User");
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
        login.setPassword(password);
        return authService.login(login);
    }

    private String changeBody(String current, String next) {
        return "{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next + "\"}";
    }

    private RefreshRequest refreshRequest(String token) {
        RefreshRequest request = new RefreshRequest();
        request.setRefreshToken(token);
        return request;
    }

    @Test
    void tc01_success_200() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email, OLD_PASSWORD);
        Instant changedAtBefore = userRepository.findByEmail(email).orElseThrow()
                .getPasswordChangedAt();
        assertThat(changedAtBefore).isNotNull();

        mockMvc.perform(put("/api/v1/users/me/password")
                        .header("Authorization", "Bearer " + login.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(changeBody(OLD_PASSWORD, NEW_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("Password changed"))
                .andExpect(jsonPath("$.data").doesNotExist());

        // Successful change moves the credential-age stamp forward.
        assertThat(userRepository.findByEmail(email).orElseThrow().getPasswordChangedAt())
                .isNotEqualTo(changedAtBefore);
    }

    @Test
    void tc02_noToken_401() throws Exception {
        mockMvc.perform(put("/api/v1/users/me/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(changeBody(OLD_PASSWORD, NEW_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tc03_refreshTokenAsAccess_401() throws Exception {
        LoginResponse login = registerAndLogin(uniqueEmail(), OLD_PASSWORD);

        mockMvc.perform(put("/api/v1/users/me/password")
                        .header("Authorization", "Bearer " + login.getRefreshToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(changeBody(OLD_PASSWORD, NEW_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tc04_wrongCurrent_401() throws Exception {
        LoginResponse login = registerAndLogin(uniqueEmail(), OLD_PASSWORD);

        mockMvc.perform(put("/api/v1/users/me/password")
                        .header("Authorization", "Bearer " + login.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(changeBody("WrongPass9", NEW_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tc05_weakNew_400() throws Exception {
        LoginResponse login = registerAndLogin(uniqueEmail(), OLD_PASSWORD);

        mockMvc.perform(put("/api/v1/users/me/password")
                        .header("Authorization", "Bearer " + login.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(changeBody(OLD_PASSWORD, "weak")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void tc06_samePassword_400() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email, OLD_PASSWORD);
        User stored = userRepository.findByEmail(email).orElseThrow();
        String hashBefore = stored.getPasswordHash();
        Instant changedAtBefore = stored.getPasswordChangedAt();
        assertThat(changedAtBefore).isNotNull();

        mockMvc.perform(put("/api/v1/users/me/password")
                        .header("Authorization", "Bearer " + login.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(changeBody(OLD_PASSWORD, OLD_PASSWORD)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value(
                        "New password must be different from current password"));

        // Rejected before any write: hash and credential-age stamp untouched.
        User after = userRepository.findByEmail(email).orElseThrow();
        assertThat(after.getPasswordHash()).isEqualTo(hashBefore);
        assertThat(after.getPasswordChangedAt()).isEqualTo(changedAtBefore);
    }

    @Test
    void tc07_dbStoresBcryptHash() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email, OLD_PASSWORD);

        mockMvc.perform(put("/api/v1/users/me/password")
                        .header("Authorization", "Bearer " + login.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(changeBody(OLD_PASSWORD, NEW_PASSWORD)))
                .andExpect(status().isOk());

        User user = userRepository.findByEmail(email).orElseThrow();
        assertThat(passwordEncoder.matches(NEW_PASSWORD, user.getPasswordHash())).isTrue();
        assertThat(user.getPasswordHash()).isNotEqualTo(NEW_PASSWORD);
        assertThat(user.getPasswordHash()).startsWith("$2");
    }

    @Test
    void tc08_oldPasswordLoginFails() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email, OLD_PASSWORD);

        mockMvc.perform(put("/api/v1/users/me/password")
                        .header("Authorization", "Bearer " + login.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(changeBody(OLD_PASSWORD, NEW_PASSWORD)))
                .andExpect(status().isOk());

        LoginRequest retry = new LoginRequest();
        retry.setEmail(email);
        retry.setPassword(OLD_PASSWORD);
        assertThatThrownBy(() -> authService.login(retry))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void tc09_newPasswordLoginSucceeds() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email, OLD_PASSWORD);

        mockMvc.perform(put("/api/v1/users/me/password")
                        .header("Authorization", "Bearer " + login.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(changeBody(OLD_PASSWORD, NEW_PASSWORD)))
                .andExpect(status().isOk());

        LoginRequest retry = new LoginRequest();
        retry.setEmail(email);
        retry.setPassword(NEW_PASSWORD);
        assertThat(authService.login(retry).getAccessToken()).isNotBlank();
    }

    @Test
    void tc10_preChangeRefreshRejected() {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email, OLD_PASSWORD);
        Long userId = userRepository.findByEmail(email).orElseThrow().getId();

        ChangePasswordRequest change = new ChangePasswordRequest();
        change.setCurrentPassword(OLD_PASSWORD);
        change.setNewPassword(NEW_PASSWORD);
        authService.changePassword(userId, change);

        assertThatThrownBy(() -> authService.refresh(refreshRequest(login.getRefreshToken())))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void tc11_allActiveTokensRevokedInScope() {
        String email = uniqueEmail();
        LoginResponse first = registerAndLogin(email, OLD_PASSWORD);
        LoginRequest secondLogin = new LoginRequest();
        secondLogin.setEmail(email);
        secondLogin.setPassword(OLD_PASSWORD);
        LoginResponse second = authService.login(secondLogin);

        Long userId = userRepository.findByEmail(email).orElseThrow().getId();
        ChangePasswordRequest change = new ChangePasswordRequest();
        change.setCurrentPassword(OLD_PASSWORD);
        change.setNewPassword(NEW_PASSWORD);
        authService.changePassword(userId, change);

        List<RefreshToken> rows = refreshTokenRepository.findByUserId(userId);
        assertThat(rows).hasSize(2);
        assertThat(rows).allMatch(row -> row.getRevokedAt() != null);
        assertThatThrownBy(() -> authService.refresh(refreshRequest(first.getRefreshToken())))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> authService.refresh(refreshRequest(second.getRefreshToken())))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void tc12_otherUserUnaffected() {
        String emailA = uniqueEmail();
        String emailB = uniqueEmail();
        LoginResponse loginA = registerAndLogin(emailA, OLD_PASSWORD);
        LoginResponse loginB = registerAndLogin(emailB, OLD_PASSWORD);

        Long userIdA = userRepository.findByEmail(emailA).orElseThrow().getId();
        ChangePasswordRequest change = new ChangePasswordRequest();
        change.setCurrentPassword(OLD_PASSWORD);
        change.setNewPassword(NEW_PASSWORD);
        authService.changePassword(userIdA, change);

        // B's session survives; A's old session does not.
        assertThat(authService.refresh(refreshRequest(loginB.getRefreshToken()))
                .getAccessToken()).isNotBlank();
        assertThatThrownBy(() -> authService.refresh(refreshRequest(loginA.getRefreshToken())))
                .isInstanceOf(UnauthorizedException.class);

        User userB = userRepository.findByEmail(emailB).orElseThrow();
        assertThat(passwordEncoder.matches(OLD_PASSWORD, userB.getPasswordHash())).isTrue();
    }

    @Test
    void tc13_inactiveUser_cannotChange() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email, OLD_PASSWORD);
        User user = userRepository.findByEmail(email).orElseThrow();
        user.setStatus(UserStatus.INACTIVE);
        userRepository.saveAndFlush(user);

        mockMvc.perform(put("/api/v1/users/me/password")
                        .header("Authorization", "Bearer " + login.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(changeBody(OLD_PASSWORD, NEW_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tc14_failedAttempt_leavesStateConsistent() {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email, OLD_PASSWORD);
        String hashBefore = userRepository.findByEmail(email).orElseThrow().getPasswordHash();

        ChangePasswordRequest wrong = new ChangePasswordRequest();
        wrong.setCurrentPassword("WrongPass9");
        wrong.setNewPassword(NEW_PASSWORD);
        Long userId = userRepository.findByEmail(email).orElseThrow().getId();
        assertThatThrownBy(() -> authService.changePassword(userId, wrong))
                .isInstanceOf(UnauthorizedException.class);

        // Neither the password nor the refresh-token state moved.
        assertThat(userRepository.findByEmail(email).orElseThrow().getPasswordHash())
                .isEqualTo(hashBefore);
        assertThat(authService.refresh(refreshRequest(login.getRefreshToken()))
                .getAccessToken()).isNotBlank();
    }

    @Test
    void tc15_concurrentChangeVsRefresh_noSuccessorEscapes() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email, OLD_PASSWORD);
        Long userId = userRepository.findByEmail(email).orElseThrow().getId();
        String oldRefresh = login.getRefreshToken();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<String> successor = new AtomicReference<>();
        AtomicReference<Throwable> changeError = new AtomicReference<>();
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
            Future<?> changeJob = pool.submit(() -> {
                try {
                    start.await();
                    ChangePasswordRequest change = new ChangePasswordRequest();
                    change.setCurrentPassword(OLD_PASSWORD);
                    change.setNewPassword(NEW_PASSWORD);
                    authService.changePassword(userId, change);
                } catch (Throwable e) {
                    changeError.set(e);
                }
            });
            start.countDown();
            refreshJob.get(30, TimeUnit.SECONDS);
            changeJob.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        // Change-password must always win the final state.
        assertThat(changeError.get()).isNull();
        LoginRequest retry = new LoginRequest();
        retry.setEmail(email);
        retry.setPassword(NEW_PASSWORD);
        assertThat(authService.login(retry).getAccessToken()).isNotBlank();

        assertThatThrownBy(() -> authService.refresh(refreshRequest(oldRefresh)))
                .isInstanceOf(UnauthorizedException.class);
        if (successor.get() != null) {
            // The loser path: refresh won the race, but its successor must
            // have been revoked by the serialized change-password.
            assertThatThrownBy(() -> authService.refresh(refreshRequest(successor.get())))
                    .isInstanceOf(UnauthorizedException.class);
        }
    }

    @Test
    void tc16_existingFlowsStillWork() throws Exception {        String email = uniqueEmail();
        String registerBody = "{\"email\":\"" + email + "\",\"password\":\""
                + OLD_PASSWORD + "\",\"fullName\":\"Pw User\"}";

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody))
                .andExpect(status().isCreated());

        // Task 9 contract: the fresh account verifies email before login.
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService, atLeastOnce()).sendEmailVerificationOtp(anyString(), otpCaptor.capture());
        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"otp\":\"" + otpCaptor.getValue() + "\"}"))
                .andExpect(status().isOk());
        Mockito.reset(mailService);

        String loginBody = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + OLD_PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").exists())
                .andExpect(jsonPath("$.data.refreshToken").exists())
                .andReturn().getResponse().getContentAsString();
        JsonNode loginJson = objectMapper.readTree(loginBody);
        String accessToken = loginJson.path("data").path("accessToken").asText();
        String refreshToken = loginJson.path("data").path("refreshToken").asText();

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value(email));

        String refreshBody = mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String rotatedRefresh = objectMapper.readTree(refreshBody)
                .path("data").path("refreshToken").asText();

        mockMvc.perform(post("/api/v1/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + rotatedRefresh + "\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + rotatedRefresh + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tc17_loginRace_noOldPasswordSessionEscapes() throws Exception {
        int flaws = 0;
        for (int round = 0; round < 10; round++) {
            String email = uniqueEmail();
            LoginResponse login = registerAndLogin(email, OLD_PASSWORD);
            Long userId = userRepository.findByEmail(email).orElseThrow().getId();
            String seededRefresh = login.getRefreshToken();

            ExecutorService pool = Executors.newFixedThreadPool(2);
            CountDownLatch start = new CountDownLatch(1);
            AtomicReference<String> racedRefresh = new AtomicReference<>();
            AtomicReference<Throwable> changeError = new AtomicReference<>();
            try {
                Future<?> loginJob = pool.submit(() -> {
                    try {
                        start.await();
                        LoginRequest attempt = new LoginRequest();
                        attempt.setEmail(email);
                        attempt.setPassword(OLD_PASSWORD);
                        racedRefresh.set(authService.login(attempt).getRefreshToken());
                    } catch (UnauthorizedException e) {
                        racedRefresh.set(null);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
                Future<?> changeJob = pool.submit(() -> {
                    try {
                        start.await();
                        ChangePasswordRequest change = new ChangePasswordRequest();
                        change.setCurrentPassword(OLD_PASSWORD);
                        change.setNewPassword(NEW_PASSWORD);
                        authService.changePassword(userId, change);
                    } catch (Throwable e) {
                        changeError.set(e);
                    }
                });
                start.countDown();
                loginJob.get(30, TimeUnit.SECONDS);
                changeJob.get(30, TimeUnit.SECONDS);
            } finally {
                pool.shutdownNow();
            }

            assertThat(changeError.get()).isNull();
            LoginRequest retry = new LoginRequest();
            retry.setEmail(email);
            retry.setPassword(NEW_PASSWORD);
            assertThat(authService.login(retry).getAccessToken()).isNotBlank();

            // Seeded token must always die.
            try {
                authService.refresh(refreshRequest(seededRefresh));
                flaws++;
            } catch (UnauthorizedException expected) {
            }
            // A login that passed the old-password check before the change
            // committed must not leave a usable session behind.
            if (racedRefresh.get() != null) {
                try {
                    authService.refresh(refreshRequest(racedRefresh.get()));
                    flaws++;
                } catch (UnauthorizedException expected) {
                }
            }
        }
        assertThat(flaws).as("sessions authenticated with the old password surviving change-password").isZero();
    }
}
