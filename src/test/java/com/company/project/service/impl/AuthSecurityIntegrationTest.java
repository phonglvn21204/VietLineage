package com.company.project.service.impl;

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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Proves the real SecurityFilterChain + JwtAuthenticationFilter behavior
 * over HTTP (TC01-TC15). Unique emails keep tests isolated (no rollback).
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuthSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    @MockBean
    private MailService mailService;

    private String uniqueEmail() {
        return "sec-" + UUID.randomUUID() + "@x.com";
    }

    private LoginResponse registerAndLogin(String email) {
        CreateUserRequest register = new CreateUserRequest();
        register.setEmail(email);
        register.setPassword("Password1");
        register.setFullName("Sec User");
        authService.register(register);
        verifyEmail(email);
        LoginRequest login = new LoginRequest();
        login.setEmail(email);
        login.setPassword("Password1");
        return authService.login(login);
    }

    private void verifyEmail(String email) {
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(mailService, atLeastOnce()).sendEmailVerificationOtp(anyString(), otpCaptor.capture());
        VerifyEmailRequest verify = new VerifyEmailRequest();
        verify.setEmail(email);
        verify.setOtp(otpCaptor.getValue());
        authService.verifyEmail(verify);
        Mockito.reset(mailService);
    }

    private String registerBody(String email) {
        return "{\"email\":\"" + email + "\",\"password\":\"Password1\",\"fullName\":\"Sec User\"}";
    }

    @Test
    void tc01_register_public() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody(uniqueEmail())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201));
    }

    @Test
    void tc02_login_public() throws Exception {
        String email = uniqueEmail();
        registerAndLogin(email);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Password1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").exists());
    }

    @Test
    void tc03_refresh_publicWithoutHeader() throws Exception {
        LoginResponse login = registerAndLogin(uniqueEmail());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + login.getRefreshToken() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200));
    }

    @Test
    void tc04_logout_publicWithoutHeader() throws Exception {
        LoginResponse login = registerAndLogin(uniqueEmail());

        mockMvc.perform(post("/api/v1/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + login.getRefreshToken() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200));
    }

    @Test
    void tc05_protected_noToken_401() throws Exception {
        mockMvc.perform(get("/api/v1/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Unauthorized"));
    }

    @Test
    void tc06_tc15_protected_validAccess_setsPrincipal() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);
        Long userId = userRepository.findByEmail(email).orElseThrow().getId();

        mockMvc.perform(get("/api/test/principal")
                        .header("Authorization", "Bearer " + login.getAccessToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.userId").value(userId));

        mockMvc.perform(get("/api/v1/users")
                        .header("Authorization", "Bearer " + login.getAccessToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void tc07_protected_refreshToken_401() throws Exception {
        LoginResponse login = registerAndLogin(uniqueEmail());

        mockMvc.perform(get("/api/test/principal")
                        .header("Authorization", "Bearer " + login.getRefreshToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tc08_protected_expiredAccess_401() throws Exception {
        JwtTokenProvider expiredProvider = new JwtTokenProvider(jwtSecret, -1000L, 604800000L);
        String expired = expiredProvider.generateAccessToken(1L);

        mockMvc.perform(get("/api/test/principal")
                        .header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tc09_protected_wrongSignature_401() throws Exception {
        JwtTokenProvider foreign = new JwtTokenProvider(
                "foreign-secret-min-32-chars-xxxxxxxxxx", 900000L, 604800000L);
        String forged = foreign.generateAccessToken(1L);

        mockMvc.perform(get("/api/test/principal")
                        .header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tc10_protected_malformed_401() throws Exception {
        mockMvc.perform(get("/api/test/principal")
                        .header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get("/api/test/principal")
                        .header("Authorization", "Bearer "))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tc11_protected_unknownUser_401() throws Exception {
        String ghost = jwtTokenProvider.generateAccessToken(999999999L);

        mockMvc.perform(get("/api/test/principal")
                        .header("Authorization", "Bearer " + ghost))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tc12_protected_inactiveUser_401() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);
        User user = userRepository.findByEmail(email).orElseThrow();
        user.setStatus(com.company.project.entity.enums.UserStatus.INACTIVE);
        userRepository.saveAndFlush(user);

        mockMvc.perform(get("/api/test/principal")
                        .header("Authorization", "Bearer " + login.getAccessToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tc13_swagger_public() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.type").value("http"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.security[0].bearerAuth").exists());
    }

    @Test
    void unknownAuthPath_notPublic() throws Exception {
        mockMvc.perform(post("/api/v1/auth/unknown-path")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tc14_no500_fromBadTokens() throws Exception {
        for (String bad : new String[]{"x", "a.b.c", "Bearer", "null", "%"}) {
            mockMvc.perform(get("/api/v1/users")
                            .header("Authorization", "Bearer " + bad))
                    .andExpect(status().isUnauthorized());
        }
    }
}
