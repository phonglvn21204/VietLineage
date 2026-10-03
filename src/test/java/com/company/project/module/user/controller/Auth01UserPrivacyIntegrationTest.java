package com.company.project.module.user.controller;

import com.company.project.common.security.JwtTokenProvider;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** AUTH-01: user profile PII is visible only to the JWT subject that owns it. */
@SpringBootTest
@AutoConfigureMockMvc
class Auth01UserPrivacyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockBean
    private MailService mailService;

    private User newUser(String label) {
        String suffix = UUID.randomUUID().toString();
        return users.saveAndFlush(User.builder()
                .email(label + "-" + suffix + "@example.test")
                .passwordHash("not-used-by-this-test")
                .fullName(label + " Original")
                .phone("0900" + suffix.substring(0, 6))
                .status(UserStatus.ACTIVE)
                .emailVerified(true)
                .phoneVerified(false)
                .build());
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.generateAccessToken(user.getId());
    }

    @Test
    void auth01_01_ownerCanReadMe() throws Exception {
        User userA = newUser("user-a");

        mockMvc.perform(get("/api/v1/users/me").header("Authorization", bearer(userA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(userA.getId()))
                .andExpect(jsonPath("$.data.email").value(userA.getEmail()));
    }

    @Test
    void auth01_02_ownerCanReadOwnId() throws Exception {
        User userA = newUser("user-a");

        mockMvc.perform(get("/api/v1/users/{id}", userA.getId())
                        .header("Authorization", bearer(userA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(userA.getId()))
                .andExpect(jsonPath("$.data.email").value(userA.getEmail()));
    }

    @Test
    void auth01_03_crossUserReadIsForbiddenWithoutTargetPii() throws Exception {
        User userA = newUser("user-a");
        User userB = newUser("user-b");

        MvcResult result = mockMvc.perform(get("/api/v1/users/{id}", userB.getId())
                        .header("Authorization", bearer(userA)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andReturn();

        assertThat(result.getResponse().getContentAsString())
                .doesNotContain(userB.getEmail())
                .doesNotContain(userB.getPhone());
    }

    @Test
    void auth01_04_reverseCrossUserReadIsForbidden() throws Exception {
        User userA = newUser("user-a");
        User userB = newUser("user-b");

        mockMvc.perform(get("/api/v1/users/{id}", userA.getId())
                        .header("Authorization", bearer(userB)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void auth01_05_unauthenticatedReadIsUnauthorized() throws Exception {
        User userA = newUser("user-a");

        mockMvc.perform(get("/api/v1/users/{id}", userA.getId()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void auth01_06_invalidJwtReadIsUnauthorized() throws Exception {
        User userA = newUser("user-a");

        mockMvc.perform(get("/api/v1/users/{id}", userA.getId())
                        .header("Authorization", "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void auth01_07_and_08_patchMeThenReadMeReturnsOnlyUpdatedOwner() throws Exception {
        User userA = newUser("user-a");

        mockMvc.perform(patch("/api/v1/users/me")
                        .header("Authorization", bearer(userA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"User A Updated\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("User A Updated"));

        mockMvc.perform(get("/api/v1/users/me").header("Authorization", bearer(userA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(userA.getId()))
                .andExpect(jsonPath("$.data.fullName").value("User A Updated"));
    }

    @Test
    void auth01_09_crossUserPutAndDeleteRemainForbidden() throws Exception {
        User userA = newUser("user-a");
        User userB = newUser("user-b");

        mockMvc.perform(put("/api/v1/users/{id}", userB.getId())
                        .header("Authorization", bearer(userA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Attacker Update\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/users/{id}", userB.getId())
                        .header("Authorization", bearer(userA)))
                .andExpect(status().isForbidden());

        User unchanged = users.findById(userB.getId()).orElseThrow();
        assertThat(unchanged.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(unchanged.getFullName()).isEqualTo(userB.getFullName());
    }

    @Test
    void ordinaryUserCannotUseListToReadOtherUsersPii() throws Exception {
        User userA = newUser("user-a");
        User userB = newUser("user-b");

        MvcResult result = mockMvc.perform(get("/api/v1/users").header("Authorization", bearer(userA)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andReturn();

        assertThat(result.getResponse().getContentAsString())
                .doesNotContain(userB.getEmail())
                .doesNotContain(userB.getPhone());
    }
}

