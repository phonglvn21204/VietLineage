package com.company.project.module.auth.service.impl;

import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.dto.request.LoginRequest;
import com.company.project.module.auth.dto.request.VerifyEmailRequest;
import com.company.project.module.auth.dto.response.LoginResponse;
import com.company.project.module.auth.service.AuthService;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.repository.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PhoneVerificationSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @MockBean
    private MailService mailService;

    @MockBean
    private TwilioVerifyClient twilioVerifyClient;

    private String uniqueEmail() {
        return "phone-sec-" + UUID.randomUUID() + "@x.com";
    }

    private LoginResponse registerAndLogin(String email) {
        CreateUserRequest register = new CreateUserRequest();
        register.setEmail(email);
        register.setPassword("Password1");
        register.setFullName("Phone Sec User");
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

    @Test
    void sendOtp_unauthenticated_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/users/me/phone/otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"0912345678\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Unauthorized"));
    }

    @Test
    void verifyOtp_unauthenticated_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/users/me/phone/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"123456\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Unauthorized"));
    }

    @Test
    void sendOtp_invalidToken_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/users/me/phone/otp")
                        .header("Authorization", "Bearer invalid.jwt.token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"0912345678\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void sendOtp_authenticated_success() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);

        mockMvc.perform(post("/api/v1/users/me/phone/otp")
                        .header("Authorization", "Bearer " + login.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"0988888888\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200));
    }

    @Test
    void sendOtp_validInternationalNonVietnameseNumber_returns400BeforeTwilio() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);

        mockMvc.perform(post("/api/v1/users/me/phone/otp")
                        .header("Authorization", "Bearer " + login.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"+14155552671\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Only Vietnamese phone numbers are supported"));

        verify(twilioVerifyClient, never()).sendOtp(anyString());
    }

    @Test
    void verifyOtp_authenticated_success() throws Exception {
        String email = uniqueEmail();
        LoginResponse login = registerAndLogin(email);

        // 1. Send OTP
        mockMvc.perform(post("/api/v1/users/me/phone/otp")
                        .header("Authorization", "Bearer " + login.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"0999999999\"}"))
                .andExpect(status().isOk());

        when(twilioVerifyClient.checkOtp("+84999999999", "123456")).thenReturn(true);

        // 2. Verify OTP
        mockMvc.perform(post("/api/v1/users/me/phone/verify")
                        .header("Authorization", "Bearer " + login.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200));
    }

    @Test
    void updateUser_crossUserProfileUpdate_returns403AndLeavesTargetUnchanged() throws Exception {
        LoginResponse userA = registerAndLogin(uniqueEmail());
        String userBEmail = uniqueEmail();
        LoginResponse userB = registerAndLogin(userBEmail);
        Long userBId = userB.getUser().getId();

        mockMvc.perform(put("/api/v1/users/{id}", userBId)
                        .header("Authorization", "Bearer " + userA.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Hacked Name\",\"phone\":\"0912345678\",\"avatarUrl\":\"https://x.test/a.png\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        var unchanged = userRepository.findById(userBId).orElseThrow();
        org.assertj.core.api.Assertions.assertThat(unchanged.getEmail()).isEqualTo(userBEmail);
        org.assertj.core.api.Assertions.assertThat(unchanged.getFullName()).isEqualTo("Phone Sec User");
        org.assertj.core.api.Assertions.assertThat(unchanged.getPhone()).isNull();
        org.assertj.core.api.Assertions.assertThat(unchanged.getVerifiedPhone()).isNull();
        org.assertj.core.api.Assertions.assertThat(unchanged.isPhoneVerified()).isFalse();
    }

    @Test
    void updateUser_phoneField_returns400AndDirectsOtpWorkflow() throws Exception {
        LoginResponse user = registerAndLogin(uniqueEmail());

        mockMvc.perform(put("/api/v1/users/{id}", user.getUser().getId())
                        .header("Authorization", "Bearer " + user.getAccessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"0912345678\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Use the phone OTP workflow to change phone number"));
    }

    @Test
    void deactivate_crossUser_returns403AndTargetRemainsActive() throws Exception {
        LoginResponse userA = registerAndLogin(uniqueEmail());
        LoginResponse userB = registerAndLogin(uniqueEmail());
        Long userBId = userB.getUser().getId();

        mockMvc.perform(delete("/api/v1/users/{id}", userBId)
                        .header("Authorization", "Bearer " + userA.getAccessToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        org.assertj.core.api.Assertions.assertThat(userRepository.findById(userBId).orElseThrow().getStatus())
                .isEqualTo(com.company.project.module.user.enums.UserStatus.ACTIVE);
    }

    @Test
    void deactivate_self_returns204AndMarksUserInactive() throws Exception {
        LoginResponse user = registerAndLogin(uniqueEmail());
        Long userId = user.getUser().getId();

        mockMvc.perform(delete("/api/v1/users/{id}", userId)
                        .header("Authorization", "Bearer " + user.getAccessToken()))
                .andExpect(status().isNoContent());

        org.assertj.core.api.Assertions.assertThat(userRepository.findById(userId).orElseThrow().getStatus())
                .isEqualTo(com.company.project.module.user.enums.UserStatus.INACTIVE);
    }
}

