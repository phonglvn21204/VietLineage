package com.company.project.module.auth.controller;

import com.company.project.common.exception.UnauthorizedException;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.repository.RefreshTokenRepository;
import com.company.project.module.auth.service.GoogleIdTokenVerifierPort;
import com.company.project.module.auth.service.GoogleIdentity;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.PlatformRole;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Local integration tests: Google verification is mocked, JWT and DB are real. */
@SpringBootTest
@AutoConfigureMockMvc
class GoogleLoginIntegrationTest {

    private static final String EXISTING_PASSWORD = "Password1";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private UserRepository users;
    @Autowired private RefreshTokenRepository refreshTokens;
    @Autowired private PasswordEncoder passwordEncoder;

    @MockBean private GoogleIdTokenVerifierPort googleVerifier;
    @MockBean private MailService mailService;

    private String uniqueEmail() {
        return "google-" + UUID.randomUUID() + "@example.com";
    }

    private String uniqueSubject() {
        return "google-sub-" + UUID.randomUUID();
    }

    private String postGoogle(String token) throws Exception {
        return mvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(java.util.Map.of("idToken", token))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.refreshToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void firstGoogleLogin_createsVerifiedUser_issuesJwt_getMe() throws Exception {
        String email = uniqueEmail(), sub = uniqueSubject();
        when(googleVerifier.verify("first"))
                .thenReturn(new GoogleIdentity(sub, email, "A Google User", null));

        JsonNode result = json.readTree(postGoogle("first"));
        User stored = users.findByEmail(email).orElseThrow();
        assertThat(stored.getGoogleSubject()).isEqualTo(sub);
        assertThat(stored.isEmailVerified()).isTrue();
        assertThat(stored.isPhoneVerified()).isFalse();
        assertThat(stored.getPasswordHash()).startsWith("$2");
        assertThat(refreshTokens.findByUserId(stored.getId())).hasSize(1);

        mvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer "
                                + result.path("data").path("accessToken").asText()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value(email));
    }

    @Test
    void returningGoogleSubject_usesSameUserAndRefreshRotation() throws Exception {
        String email = uniqueEmail(), sub = uniqueSubject();
        when(googleVerifier.verify("again"))
                .thenReturn(new GoogleIdentity(sub, email, "A Google User", null));
        JsonNode first = json.readTree(postGoogle("again"));
        JsonNode second = json.readTree(postGoogle("again"));
        assertThat(first.path("data").path("user").path("id").asLong())
                .isEqualTo(second.path("data").path("user").path("id").asLong());

        String refreshToken = second.path("data").path("refreshToken").asText();
        mvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(
                                java.util.Map.of("refreshToken", refreshToken))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.refreshToken").isNotEmpty());
    }

    @Test
    void existingPasswordEmail_isNotAutomaticallyLinked() throws Exception {
        String email = uniqueEmail();
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(java.util.Map.of(
                                "email", email,
                                "password", "Password1",
                                "fullName", "Existing User"))))
                .andExpect(status().isCreated());
        when(googleVerifier.verify("collision"))
                .thenReturn(new GoogleIdentity(uniqueSubject(), email, "Different Google", null));

        mvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"collision\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("GOOGLE_ACCOUNT_LINK_REQUIRED"))
                .andExpect(cookie().doesNotExist("vl_refresh_token"));
        assertThat(users.findByEmail(email).orElseThrow().getGoogleSubject()).isNull();
    }

    @Test
    void googleLinkWithCurrentPassword_reusesExistingAccountAndIssuesSession() throws Exception {
        User account = passwordAccount(UserStatus.ACTIVE, true, null);
        String subject = uniqueSubject();
        when(googleVerifier.verify("link"))
                .thenReturn(new GoogleIdentity(subject, account.getEmail(), "Different Google Name", null));

        mvc.perform(post("/api/v1/auth/google/link")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody("link", EXISTING_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(account.getId()))
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.refreshToken").isNotEmpty())
                .andExpect(cookie().httpOnly("vl_refresh_token", true));

        User linked = users.findByEmail(account.getEmail()).orElseThrow();
        assertThat(linked.getGoogleSubject()).isEqualTo(subject);
        assertThat(linked.getFullName()).isEqualTo(account.getFullName());
        assertThat(linked.getAvatarUrl()).isEqualTo(account.getAvatarUrl());
        assertThat(linked.getPasswordHash()).isEqualTo(account.getPasswordHash());
        assertThat(linked.getPlatformRole()).isEqualTo(account.getPlatformRole());
        assertThat(refreshTokens.findByUserId(account.getId())).hasSize(1);

        JsonNode returning = json.readTree(postGoogle("link"));
        assertThat(returning.path("data").path("user").path("id").asLong())
                .isEqualTo(account.getId());
    }

    @Test
    void googleLinkWithWrongPassword_doesNotBindOrIssueSession() throws Exception {
        User account = passwordAccount(UserStatus.ACTIVE, true, null);
        when(googleVerifier.verify("wrong-password"))
                .thenReturn(new GoogleIdentity(uniqueSubject(), account.getEmail(), "Google User", null));

        mvc.perform(post("/api/v1/auth/google/link")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody("wrong-password", "WrongPassword1")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("GOOGLE_LINK_INVALID_PASSWORD"))
                .andExpect(cookie().doesNotExist("vl_refresh_token"));

        assertThat(users.findById(account.getId()).orElseThrow().getGoogleSubject()).isNull();
        assertThat(refreshTokens.findByUserId(account.getId())).isEmpty();
    }

    @Test
    void googleLinkRequiresVerifiedLocalEmail() throws Exception {
        User account = passwordAccount(UserStatus.ACTIVE, false, null);
        when(googleVerifier.verify("unverified"))
                .thenReturn(new GoogleIdentity(uniqueSubject(), account.getEmail(), "Google User", null));

        mvc.perform(post("/api/v1/auth/google/link")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody("unverified", EXISTING_PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(cookie().doesNotExist("vl_refresh_token"));

        assertThat(users.findById(account.getId()).orElseThrow().getGoogleSubject()).isNull();
        assertThat(refreshTokens.findByUserId(account.getId())).isEmpty();
    }

    @Test
    void googleLinkRefusesReplacingExistingSubject() throws Exception {
        String oldSubject = uniqueSubject();
        User account = passwordAccount(UserStatus.ACTIVE, true, oldSubject);
        when(googleVerifier.verify("replace-subject"))
                .thenReturn(new GoogleIdentity(uniqueSubject(), account.getEmail(), "Google User", null));

        mvc.perform(post("/api/v1/auth/google/link")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody("replace-subject", EXISTING_PASSWORD)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("GOOGLE_ACCOUNT_ALREADY_LINKED"));

        assertThat(users.findById(account.getId()).orElseThrow().getGoogleSubject()).isEqualTo(oldSubject);
        assertThat(refreshTokens.findByUserId(account.getId())).isEmpty();
    }

    @Test
    void googleLinkRefusesSubjectAlreadyBoundToAnotherUser() throws Exception {
        String subject = uniqueSubject();
        User original = passwordAccount(UserStatus.ACTIVE, true, subject);
        User target = passwordAccount(UserStatus.ACTIVE, true, null);
        when(googleVerifier.verify("other-account"))
                .thenReturn(new GoogleIdentity(subject, target.getEmail(), "Google User", null));

        mvc.perform(post("/api/v1/auth/google/link")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody("other-account", EXISTING_PASSWORD)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("GOOGLE_ACCOUNT_ALREADY_LINKED"));

        assertThat(users.findIdByGoogleSubject(subject)).contains(original.getId());
        assertThat(users.findById(target.getId()).orElseThrow().getGoogleSubject()).isNull();
        assertThat(refreshTokens.findByUserId(target.getId())).isEmpty();
    }

    @Test
    void googleLinkRefusesInactiveAccount() throws Exception {
        User account = passwordAccount(UserStatus.INACTIVE, true, null);
        when(googleVerifier.verify("inactive-link"))
                .thenReturn(new GoogleIdentity(uniqueSubject(), account.getEmail(), "Google User", null));

        mvc.perform(post("/api/v1/auth/google/link")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody("inactive-link", EXISTING_PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("GOOGLE_LINK_INVALID_PASSWORD"))
                .andExpect(cookie().doesNotExist("vl_refresh_token"));

        assertThat(users.findById(account.getId()).orElseThrow().getGoogleSubject()).isNull();
        assertThat(refreshTokens.findByUserId(account.getId())).isEmpty();
    }

    private User passwordAccount(UserStatus status, boolean emailVerified, String subject) {
        return users.saveAndFlush(User.builder()
                .email(uniqueEmail())
                .fullName("Existing User")
                .avatarUrl("https://example.com/existing-avatar.png")
                .passwordHash(passwordEncoder.encode(EXISTING_PASSWORD))
                .platformRole(PlatformRole.PLATFORM_ADMIN)
                .status(status)
                .emailVerified(emailVerified)
                .googleSubject(subject)
                .build());
    }

    private String linkBody(String token, String password) throws Exception {
        return json.writeValueAsString(Map.of("idToken", token, "currentPassword", password));
    }

    @Test
    void inactiveGoogleUser_cannotLogin() throws Exception {
        String email = uniqueEmail(), sub = uniqueSubject();
        when(googleVerifier.verify("inactive"))
                .thenReturn(new GoogleIdentity(sub, email, "Google User", null));
        postGoogle("inactive");
        User account = users.findByEmail(email).orElseThrow();
        account.setStatus(UserStatus.INACTIVE);
        users.saveAndFlush(account);

        mvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"inactive\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void badGoogleToken_rejectedByVerificationBoundary() throws Exception {
        when(googleVerifier.verify("invalid"))
                .thenThrow(new UnauthorizedException("Invalid Google ID token"));
        mvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"invalid\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void blankToken_rejectedBeforeVerification() throws Exception {
        mvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void googleCreatedAccount_hasNoKnownPassword() throws Exception {
        String email = uniqueEmail(), sub = uniqueSubject();
        when(googleVerifier.verify("no-password"))
                .thenReturn(new GoogleIdentity(sub, email, "Google User", null));
        postGoogle("no-password");
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(java.util.Map.of(
                                "email", email, "password", "Password1"))))
                .andExpect(status().isUnauthorized());
    }
}

