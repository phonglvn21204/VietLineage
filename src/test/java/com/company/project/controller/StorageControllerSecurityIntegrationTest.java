package com.company.project.controller;

import com.company.project.config.JwtTokenProvider;
import com.company.project.dto.request.PresignedUploadRequest;
import com.company.project.dto.response.PresignedUploadResponse;
import com.company.project.entity.User;
import com.company.project.entity.enums.UploadTargetType;
import com.company.project.entity.enums.UserStatus;
import com.company.project.exception.BadRequestException;
import com.company.project.exception.ServiceUnavailableException;
import com.company.project.repository.UserRepository;
import com.company.project.service.StorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class StorageControllerSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private StorageService storageService;

    private User testUser;
    private String jwt;
    private PresignedUploadRequest validRequest;

    @BeforeEach
    void setUp() {
        testUser = userRepository.saveAndFlush(User.builder()
                .email("storage-it-" + UUID.randomUUID() + "@example.com")
                .passwordHash("unused")
                .fullName("Storage IT User")
                .emailVerified(true)
                .status(UserStatus.ACTIVE)
                .build());
        jwt = "Bearer " + jwtTokenProvider.generateAccessToken(testUser.getId());

        validRequest = PresignedUploadRequest.builder()
                .targetType(UploadTargetType.USER_AVATAR)
                .fileName("avatar.jpg")
                .contentType("image/jpeg")
                .fileSize(1024 * 1024L)
                .build();
    }

    @Test
    void unauthenticatedRequest_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/storage/presigned-upload-url")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest)))
                .andExpect(status().isUnauthorized());

        verify(storageService, never()).generatePresignedUploadUrl(any(), any());
    }

    @Test
    void refreshTokenAsBearer_returns401() throws Exception {
        String refreshJwt = "Bearer " + jwtTokenProvider.generateRefreshToken(testUser.getId());

        mockMvc.perform(post("/api/v1/storage/presigned-upload-url")
                        .header("Authorization", refreshJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest)))
                .andExpect(status().isUnauthorized());

        verify(storageService, never()).generatePresignedUploadUrl(any(), any());
    }

    @Test
    void authenticatedValidRequest_returns200AndPresignedData() throws Exception {
        PresignedUploadResponse mockResponse = PresignedUploadResponse.builder()
                .uploadUrl("https://dummy.r2.cloudflarestorage.com/vietlineage-media/upload?sig=abc")
                .publicUrl("https://media.vietlineage.vn/avatars/users/1/uuid.jpg")
                .objectKey("avatars/users/1/uuid.jpg")
                .httpMethod("PUT")
                .expiresAt(Instant.now().plusSeconds(600))
                .requiredHeaders(Map.of("Content-Type", "image/jpeg"))
                .build();

        when(storageService.generatePresignedUploadUrl(eq(testUser.getId()), any(PresignedUploadRequest.class)))
                .thenReturn(mockResponse);

        mockMvc.perform(post("/api/v1/storage/presigned-upload-url")
                        .header("Authorization", jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.uploadUrl").value("https://dummy.r2.cloudflarestorage.com/vietlineage-media/upload?sig=abc"))
                .andExpect(jsonPath("$.data.publicUrl").value("https://media.vietlineage.vn/avatars/users/1/uuid.jpg"))
                .andExpect(jsonPath("$.data.objectKey").value("avatars/users/1/uuid.jpg"))
                .andExpect(jsonPath("$.data.httpMethod").value("PUT"))
                .andExpect(jsonPath("$.data.requiredHeaders['Content-Type']").value("image/jpeg"));

        verify(storageService).generatePresignedUploadUrl(eq(testUser.getId()), any(PresignedUploadRequest.class));
    }

    @Test
    void invalidRequestBody_missingFields_returns400() throws Exception {
        PresignedUploadRequest invalid = PresignedUploadRequest.builder()
                .fileName("")
                .build();

        mockMvc.perform(post("/api/v1/storage/presigned-upload-url")
                        .header("Authorization", jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());

        verify(storageService, never()).generatePresignedUploadUrl(any(), any());
    }

    @Test
    void serviceThrowsBadRequest_returns400() throws Exception {
        when(storageService.generatePresignedUploadUrl(eq(testUser.getId()), any(PresignedUploadRequest.class)))
                .thenThrow(new BadRequestException("Unsupported image type"));

        mockMvc.perform(post("/api/v1/storage/presigned-upload-url")
                        .header("Authorization", jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Unsupported image type"));
    }

    @Test
    void serviceThrowsServiceUnavailable_returns503() throws Exception {
        when(storageService.generatePresignedUploadUrl(eq(testUser.getId()), any(PresignedUploadRequest.class)))
                .thenThrow(new ServiceUnavailableException("Storage service is not configured"));

        mockMvc.perform(post("/api/v1/storage/presigned-upload-url")
                        .header("Authorization", jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("Storage service is not configured"));
    }
}
