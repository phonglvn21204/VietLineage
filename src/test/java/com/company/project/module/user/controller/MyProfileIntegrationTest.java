package com.company.project.module.user.controller;

import com.company.project.common.security.JwtTokenProvider;
import com.company.project.module.auth.service.GoogleIdTokenVerifierPort;
import com.company.project.module.auth.service.GoogleIdentity;
import com.company.project.module.user.entity.User;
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
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real SecurityFilterChain + controller/service + JPA (default H2 profile). */
@SpringBootTest
@AutoConfigureMockMvc
class MyProfileIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtTokenProvider tokens;
    @Autowired private UserRepository users;
    @MockBean private GoogleIdTokenVerifierPort googleVerifier;

    private User newUser() {
        return users.saveAndFlush(User.builder()
                .email("profile-" + UUID.randomUUID() + "@example.com")
                .passwordHash("unused-password-hash")
                .fullName("Original Name")
                .avatarUrl("https://example.com/old.png")
                .phone("+84912345678")
                .verifiedPhone(null)
                .phoneVerified(false)
                .emailVerified(true)
                .googleSubject("google-" + UUID.randomUUID())
                .status(UserStatus.ACTIVE)
                .build());
    }

    private String bearer(User user) {
        return "Bearer " + tokens.generateAccessToken(user.getId());
    }

    private String requestJson(Object body) throws Exception {
        return objectMapper.writeValueAsString(body);
    }

    @Test
    void patchWithoutToken_returns401() throws Exception {
        mvc.perform(patch("/api/v1/users/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"New Name\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void patchWithRefreshToken_returns401() throws Exception {
        User user = newUser();
        mvc.perform(patch("/api/v1/users/me")
                        .header("Authorization", "Bearer " + tokens.generateRefreshToken(user.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"New Name\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void patchNameAndAvatar_updatesOnlyOwnUser_andGetMeReflectsResult() throws Exception {
        User owner = newUser();
        User other = newUser();
        String access = bearer(owner);
        mvc.perform(patch("/api/v1/users/me")
                        .header("Authorization", access)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson(Map.of(
                                "fullName", "  Nguyễn Văn Phong  ",
                                "avatarUrl", " https://cdn.example.com/avatar.png "))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(owner.getId()))
                .andExpect(jsonPath("$.data.fullName").value("Nguyễn Văn Phong"))
                .andExpect(jsonPath("$.data.avatarUrl").value("https://cdn.example.com/avatar.png"))
                .andExpect(jsonPath("$.data.emailVerified").value(true))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.googleSubject").doesNotExist())
                .andExpect(jsonPath("$.data.verifiedPhone").doesNotExist());

        mvc.perform(get("/api/v1/users/me").header("Authorization", access))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("Nguyễn Văn Phong"))
                .andExpect(jsonPath("$.data.avatarUrl").value("https://cdn.example.com/avatar.png"));

        User persisted = users.findById(owner.getId()).orElseThrow();
        assertThat(persisted.getEmail()).isEqualTo(owner.getEmail());
        assertThat(persisted.getPhone()).isEqualTo(owner.getPhone());
        assertThat(persisted.isPhoneVerified()).isFalse();
        assertThat(persisted.getGoogleSubject()).isEqualTo(owner.getGoogleSubject());
        assertThat(persisted.getPasswordHash()).isEqualTo(owner.getPasswordHash());
        assertThat(users.findById(other.getId()).orElseThrow().getFullName())
                .isEqualTo("Original Name");
    }

    @Test
    void patchOnlyName_preservesAvatar() throws Exception {
        User user = newUser();
        mvc.perform(patch("/api/v1/users/me")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Updated Name\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("Updated Name"))
                .andExpect(jsonPath("$.data.avatarUrl").value("https://example.com/old.png"));
    }

    @Test
    void patchOnlyAvatar_preservesName() throws Exception {
        User user = newUser();
        mvc.perform(patch("/api/v1/users/me")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"avatarUrl\":\"https://example.org/new.jpg\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("Original Name"))
                .andExpect(jsonPath("$.data.avatarUrl").value("https://example.org/new.jpg"));
    }

    @Test
    void avatarNull_clearsAvatar() throws Exception {
        User user = newUser();
        mvc.perform(patch("/api/v1/users/me")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"avatarUrl\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avatarUrl").doesNotExist());
        assertThat(users.findById(user.getId()).orElseThrow().getAvatarUrl()).isNull();
    }

    @Test
    void blankAvatar_clearsAvatar() throws Exception {
        User user = newUser();
        mvc.perform(patch("/api/v1/users/me")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"avatarUrl\":\"  \"}"))
                .andExpect(status().isOk());
        assertThat(users.findById(user.getId()).orElseThrow().getAvatarUrl()).isNull();
    }

    @Test
    void fullNameNull_rejectedWithoutChangingAvatar() throws Exception {
        User user = newUser();
        mvc.perform(patch("/api/v1/users/me")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"avatarUrl\":\"https://example.com/changed.png\",\"fullName\":null}"))
                .andExpect(status().isBadRequest());
        assertThat(users.findById(user.getId()).orElseThrow().getAvatarUrl())
                .isEqualTo("https://example.com/old.png");
    }

    @Test
    void emptyOrWhitespaceName_rejected() throws Exception {
        User user = newUser();
        for (String name : new String[]{"", "   ", "X", " " + "x".repeat(101)}) {
            mvc.perform(patch("/api/v1/users/me")
                            .header("Authorization", bearer(user))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(requestJson(Map.of("fullName", name))))
                    .andExpect(status().isBadRequest());
        }
        assertThat(users.findById(user.getId()).orElseThrow().getFullName())
                .isEqualTo("Original Name");
    }

    @Test
    void emptyPatch_rejected() throws Exception {
        User user = newUser();
        mvc.perform(patch("/api/v1/users/me")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void nonObjectAndWrongTypes_rejected() throws Exception {
        User user = newUser();
        for (String json : new String[]{"[]", "null", "\"abc\"",
                "{\"fullName\":23}", "{\"avatarUrl\":false}"}) {
            mvc.perform(patch("/api/v1/users/me")
                            .header("Authorization", bearer(user))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void sensitiveAndUnknownFields_rejected_atomically() throws Exception {
        User user = newUser();
        for (String forbidden : new String[]{
                "phone", "email", "status", "passwordHash", "googleSubject", "verifiedPhone",
                "phoneVerified", "emailVerified", "id", "role", "unknownField"}) {
            mvc.perform(patch("/api/v1/users/me")
                            .header("Authorization", bearer(user))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(requestJson(Map.of(
                                    "fullName", "Changed Name", forbidden, "attacker-value"))))
                    .andExpect(status().isBadRequest());
        }
        assertThat(users.findById(user.getId()).orElseThrow().getFullName())
                .isEqualTo("Original Name");
    }

    @Test
    void invalidAvatarUrl_rejected() throws Exception {
        User user = newUser();
        for (String url : new String[]{"javascript:alert(1)", "data:image/png;base64,AA",
                "file:///etc/passwd", "/relative.png", "https://", "https://bad host/img.png",
                "https://name:pass@example.com/x", "https://example.com/" + "x".repeat(260)}) {
            mvc.perform(patch("/api/v1/users/me")
                            .header("Authorization", bearer(user))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(requestJson(Map.of("avatarUrl", url))))
                    .andExpect(status().isBadRequest());
        }
        assertThat(users.findById(user.getId()).orElseThrow().getAvatarUrl())
                .isEqualTo("https://example.com/old.png");
    }

    @Test
    void inactiveUserAccessToken_rejected() throws Exception {
        User user = newUser();
        String access = bearer(user);
        user.setStatus(UserStatus.INACTIVE);
        users.saveAndFlush(user);
        mvc.perform(patch("/api/v1/users/me")
                        .header("Authorization", access)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Changed Name\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void legacyPutPhoneStillRejected_andOtherUsersNotWritable() throws Exception {
        User user = newUser();
        User other = newUser();
        mvc.perform(put("/api/v1/users/{id}", user.getId())
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"0912345678\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/users/{id}", other.getId())
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Attacker Name\"}"))
                .andExpect(status().isForbidden());
        assertThat(users.findById(other.getId()).orElseThrow().getFullName())
                .isEqualTo("Original Name");
    }

    @Test
    void responseAndDatabaseContainNoNewCredentialOrGoogleLink() throws Exception {
        User user = newUser();
        String response = mvc.perform(patch("/api/v1/users/me")
                        .header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"avatarUrl\":\"https://example.com/updated.png\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode data = objectMapper.readTree(response).path("data");
        assertThat(data.has("passwordHash")).isFalse();
        assertThat(data.has("googleSubject")).isFalse();
        assertThat(data.has("verifiedPhone")).isFalse();
        assertThat(data.has("emailVerified")).isTrue();
        assertThat(users.findById(user.getId()).orElseThrow().getEmail()).isEqualTo(user.getEmail());
    }
    @Test
    void returningGoogleLogin_doesNotOverwriteCustomizedProfile() throws Exception {
        User user = newUser();
        String token = bearer(user);
        mvc.perform(patch("/api/v1/users/me")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson(Map.of(
                                "fullName", "My Chosen Name",
                                "avatarUrl", "https://example.com/customized.png"))))
                .andExpect(status().isOk());

        when(googleVerifier.verify("google-profile-test"))
                .thenReturn(new GoogleIdentity(user.getGoogleSubject(), user.getEmail(),
                        "Google Provider Name", "https://example.com/provider.png"));
        mvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"google-profile-test\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(user.getId()))
                .andExpect(jsonPath("$.data.user.fullName").value("My Chosen Name"))
                .andExpect(jsonPath("$.data.user.avatarUrl")
                        .value("https://example.com/customized.png"));
        assertThat(users.findById(user.getId()).orElseThrow().getFullName())
                .isEqualTo("My Chosen Name");
    }
}

