package com.company.project.module.auth.controller;

import com.company.project.common.exception.UnauthorizedException;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.repository.RefreshTokenRepository;
import com.company.project.module.auth.service.GoogleIdTokenVerifierPort;
import com.company.project.module.auth.service.GoogleIdentity;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Local integration tests: Google verification is mocked, JWT and DB are real. */
@SpringBootTest
@AutoConfigureMockMvc
class GoogleLoginIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private UserRepository users;
    @Autowired private RefreshTokenRepository refreshTokens;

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
                .andExpect(status().isConflict());
        assertThat(users.findByEmail(email).orElseThrow().getGoogleSubject()).isNull();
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

