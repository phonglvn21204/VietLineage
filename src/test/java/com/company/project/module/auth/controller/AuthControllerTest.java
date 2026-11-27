package com.company.project.module.auth.controller;

import com.company.project.common.exception.GlobalExceptionHandler;
import com.company.project.common.exception.UnauthorizedException;
import com.company.project.module.auth.dto.request.LoginRequest;
import com.company.project.module.auth.dto.request.RefreshRequest;
import com.company.project.module.auth.dto.response.LoginResponse;
import com.company.project.module.auth.dto.response.RefreshResponse;
import com.company.project.module.auth.dto.response.VerifyResetOtpResponse;
import com.company.project.module.auth.service.AuthService;
import com.company.project.module.auth.support.RefreshCookieSupport;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.dto.response.UserResponse;
import com.company.project.module.user.enums.UserStatus;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    @Mock
    private AuthService authService;

    private MockMvc mockMvc;

    @BeforeEach
    void setup() {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
        objectMapper.registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule());
        objectMapper.disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        RefreshCookieSupport refreshCookieSupport = new RefreshCookieSupport(
                "vl_refresh_token", false, "Lax", "/api/v1/auth", 604_800_000L);

        mockMvc = MockMvcBuilders.standaloneSetup(new AuthController(authService, refreshCookieSupport))
                .setMessageConverters(new org.springframework.http.converter.json.MappingJackson2HttpMessageConverter(objectMapper))
                .setValidator(validator)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void register_returnsHttp201AndBody201() throws Exception {
        when(authService.register(any())).thenReturn(UserResponse.builder()
                .id(1L).email("a@b.com").fullName("Test User").status(UserStatus.ACTIVE).build());

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"password\":\"Password1\",\"fullName\":\"Test User\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.data.email").value("a@b.com"));
    }

    @Test
    void register_paddedUppercaseEmail_passesValidationNormalized() throws Exception {
        when(authService.register(any())).thenReturn(UserResponse.builder()
                .id(1L).email("phong2@gmail.com").build());

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"  PHONG2@GMAIL.COM  \",\"password\":\"Password1\",\"fullName\":\"Phong Test\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201));

        ArgumentCaptor<CreateUserRequest> captor = ArgumentCaptor.forClass(CreateUserRequest.class);
        verify(authService).register(captor.capture());
        assertThat(captor.getValue().getEmail()).isEqualTo("phong2@gmail.com");
    }

    @Test
    void login_paddedUppercaseEmail_passesValidationNormalized() throws Exception {
        when(authService.login(any())).thenReturn(LoginResponse.builder()
                .accessToken("test-token").tokenType("Bearer").expiresIn(900L).build());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"  PHONG2@GMAIL.COM  \",\"password\":\"Password1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200));

        ArgumentCaptor<LoginRequest> captor = ArgumentCaptor.forClass(LoginRequest.class);
        verify(authService).login(captor.capture());
        assertThat(captor.getValue().getEmail()).isEqualTo("phong2@gmail.com");
    }

    @Test
    void refresh_validToken_returnsHttp200() throws Exception {
        when(authService.refresh(any())).thenReturn(RefreshResponse.builder()
                .accessToken("new-access").refreshToken("new-refresh")
                .tokenType("Bearer").expiresIn(900L).build());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"old-refresh\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.accessToken").value("new-access"))
                .andExpect(jsonPath("$.data.refreshToken").value("new-refresh"))
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.expiresIn").value(900));

        ArgumentCaptor<RefreshRequest> captor = ArgumentCaptor.forClass(RefreshRequest.class);
        verify(authService).refresh(captor.capture());
        assertThat(captor.getValue().getRefreshToken()).isEqualTo("old-refresh");
    }

    @Test
    void logout_validToken_returnsHttp200() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"old-refresh\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200));

        ArgumentCaptor<RefreshRequest> captor = ArgumentCaptor.forClass(RefreshRequest.class);
        verify(authService).logout(captor.capture());
        assertThat(captor.getValue().getRefreshToken()).isEqualTo("old-refresh");
    }

    @Test
    void forgotPassword_validEmail_returnsGeneric200() throws Exception {
        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value(
                        "If the email is registered, a reset code will be sent"));
    }

    @Test
    void forgotPassword_badEmail_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void verifyResetOtp_valid_returnsResetToken() throws Exception {
        when(authService.verifyResetOtp(any())).thenReturn(VerifyResetOtpResponse.builder()
                .resetToken("reset-token").expiresIn(600L)
                .passwordChangedAt(Instant.parse("2026-01-02T03:04:05Z")).build());

        mockMvc.perform(post("/api/v1/auth/verify-reset-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"otp\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.resetToken").value("reset-token"))
                .andExpect(jsonPath("$.data.expiresIn").value(600))
                .andExpect(jsonPath("$.data.passwordChangedAt").exists());
    }

    @Test
    void login_wrongPassword_keepsLegacyResponseShape() throws Exception {
        when(authService.login(any()))
                .thenThrow(new UnauthorizedException("Invalid email or password"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"password\":\"Wrong1abc\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid email or password"))
                // No credential metadata leaks on a failed login.
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void verifyResetOtp_malformedOtp_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/verify-reset-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"otp\":\"12\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void resetPassword_weakPassword_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resetToken\":\"t\",\"newPassword\":\"weak\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void resetPassword_valid_returns200() throws Exception {
        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resetToken\":\"t\",\"newPassword\":\"Password2\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("Password reset successfully"));
    }

    @Test
    void verifyEmail_valid_returns200() throws Exception {
        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"otp\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value("Email verified"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void verifyEmail_malformedOtp_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"otp\":\"12\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void resendVerificationOtp_valid_returnsGeneric200() throws Exception {
        mockMvc.perform(post("/api/v1/auth/resend-verification-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.message").value(
                        "If the email is registered and not yet verified, a verification code will be sent"));
    }

    @Test
    void resendVerificationOtp_badEmail_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/resend-verification-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void login_setsHttpOnlyRefreshCookie() throws Exception {
        when(authService.login(any())).thenReturn(LoginResponse.builder()
                .accessToken("test-access")
                .refreshToken("test-refresh")
                .tokenType("Bearer")
                .expiresIn(900L)
                .build());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"password\":\"Password1\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("vl_refresh_token=test-refresh"),
                        containsString("HttpOnly"),
                        containsString("Path=/api/v1/auth"),
                        containsString("SameSite=Lax"))));
    }

    @Test
    void refresh_withHttpOnlyCookieWithoutBody_rotatesCookieAndReturns200() throws Exception {
        when(authService.refresh(any())).thenReturn(RefreshResponse.builder()
                .accessToken("new-access")
                .refreshToken("new-refresh")
                .tokenType("Bearer")
                .expiresIn(900L)
                .build());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("vl_refresh_token", "cookie-refresh")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.accessToken").value("new-access"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("vl_refresh_token=new-refresh"),
                        containsString("HttpOnly"))));

        ArgumentCaptor<RefreshRequest> captor = ArgumentCaptor.forClass(RefreshRequest.class);
        verify(authService).refresh(captor.capture());
        assertThat(captor.getValue().getRefreshToken()).isEqualTo("cookie-refresh");
    }

    @Test
    void refresh_withoutBodyAndCookie_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/refresh"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void logout_withHttpOnlyCookieWithoutBody_clearsCookieAndReturns200() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout")
                        .cookie(new Cookie("vl_refresh_token", "cookie-refresh")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("vl_refresh_token="),
                        containsString("Max-Age=0"),
                        containsString("HttpOnly"))));

        ArgumentCaptor<RefreshRequest> captor = ArgumentCaptor.forClass(RefreshRequest.class);
        verify(authService).logout(captor.capture());
        assertThat(captor.getValue().getRefreshToken()).isEqualTo("cookie-refresh");
    }
}

