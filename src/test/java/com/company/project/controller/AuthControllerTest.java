package com.company.project.controller;

import com.company.project.dto.request.CreateUserRequest;
import com.company.project.dto.request.LoginRequest;
import com.company.project.dto.request.RefreshRequest;
import com.company.project.dto.response.LoginResponse;
import com.company.project.dto.response.RefreshResponse;
import com.company.project.dto.response.UserResponse;
import com.company.project.entity.enums.UserStatus;
import com.company.project.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
        mockMvc = MockMvcBuilders.standaloneSetup(new AuthController(authService))
                .setValidator(validator)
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
}
