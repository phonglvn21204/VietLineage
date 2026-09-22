package com.company.project.controller;

import com.company.project.config.JwtTokenProvider;
import com.company.project.dto.request.CreateUserRequest;
import com.company.project.dto.request.LoginRequest;
import com.company.project.dto.request.VerifyEmailRequest;
import com.company.project.dto.response.LoginResponse;
import com.company.project.entity.User;
import com.company.project.repository.UserRepository;
import com.company.project.service.AuthService;
import com.company.project.service.MailService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Task 6: GET /api/v1/users/me qua SecurityFilterChain thật.
 */
@SpringBootTest
@AutoConfigureMockMvc
class UserMeIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockBean
    private MailService mailService;

    private String uniqueEmail() {
        return "me-" + UUID.randomUUID() + "@x.com";
    }

    private LoginResponse registerAndLogin(String email) {
        CreateUserRequest register = new CreateUserRequest();
        register.setEmail(email);
        register.setPassword("Password1");
        register.setFullName("Me User");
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

    @Test
    void tc01_noToken_401() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tc02_validAccess_200() throws Exception {
        LoginResponse login = registerAndLogin(uniqueEmail());

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + login.getAccessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.email").exists())
                .andExpect(jsonPath("$.data.id").exists());
    }

    @Test
    void tc03_returnsOwnerOfToken() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);
        Long expectedId = userRepository.findByEmail(email).orElseThrow().getId();

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + login.getAccessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(expectedId))
                .andExpect(jsonPath("$.data.email").value(email));
    }

    @Test
    void tc04_refreshToken_401() throws Exception {
        LoginResponse login = registerAndLogin(uniqueEmail());

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + login.getRefreshToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tc05_wrongSignature_401() throws Exception {
        JwtTokenProvider foreign = new JwtTokenProvider(
                "foreign-secret-min-32-chars-xxxxxxxxxx", 900000L, 604800000L);
        String forged = foreign.generateAccessToken(1L);

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tc06_inactiveUser_401() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);
        User user = userRepository.findByEmail(email).orElseThrow();
        user.setStatus(com.company.project.entity.enums.UserStatus.INACTIVE);
        userRepository.saveAndFlush(user);

        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + login.getAccessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tc07_noPasswordHashLeaked() throws Exception {
        LoginResponse login = registerAndLogin(uniqueEmail());

        MvcResult result = mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + login.getAccessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(body)
                .doesNotContain("passwordHash")
                .doesNotContain("refreshToken")
                .doesNotContain("jwt");
    }

    @Test
    void tc08_legacyGetById_stillWorks() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);
        Long id = userRepository.findByEmail(email).orElseThrow().getId();

        mockMvc.perform(get("/api/v1/users/{id}", id)
                        .header("Authorization", "Bearer " + login.getAccessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id))
                .andExpect(jsonPath("$.data.email").value(email));
    }

    @Test
    void tc09_me_notMappedAsId() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);
        Long id = userRepository.findByEmail(email).orElseThrow().getId();

        // Nếu "/me" bị route {id} bắt nhầm, Spring báo 400 (không convert "me" sang Long).
        // 200 + đúng id chứng minh mapping literal "/me" thắng template "/{id}".
        mockMvc.perform(get("/api/v1/users/me")
                        .header("Authorization", "Bearer " + login.getAccessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id))
                .andExpect(jsonPath("$.data.email").value(email));

        // Đối chiếu: /{id} trả cùng bản ghi với /me.
        mockMvc.perform(get("/api/v1/users/{id}", id)
                        .header("Authorization", "Bearer " + login.getAccessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id));
    }
}
