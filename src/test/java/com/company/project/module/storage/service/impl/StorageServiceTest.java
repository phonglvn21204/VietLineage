package com.company.project.module.storage.service.impl;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.ServiceUnavailableException;
import com.company.project.module.storage.dto.request.PresignedUploadRequest;
import com.company.project.module.storage.dto.response.PresignedUploadResponse;
import com.company.project.module.storage.enums.UploadTargetType;
import com.company.project.module.storage.support.PrivateMediaObjects;
import java.net.URL;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.ArgumentCaptor;

@ExtendWith(MockitoExtension.class)
class StorageServiceTest {

    @Mock
    private S3Presigner s3Presigner;

    private S3StorageServiceImpl storageService;

    @BeforeEach
    void setUp() {
        storageService = new S3StorageServiceImpl(
                s3Presigner,
                "vietlineage-media",
                "https://dummy.r2.cloudflarestorage.com",
                "auto",
                "dummy-access-key",
                "dummy-secret-key",
                "https://cdn.vietlineage.vn",
                10, mock(PrivateMediaObjects.class)
        );
    }

    private void mockPresignerSuccess() throws Exception {
        PresignedPutObjectRequest presigned = mock(PresignedPutObjectRequest.class);
        when(presigned.url()).thenReturn(new URL("https://dummy.r2.cloudflarestorage.com/vietlineage-media/test?sig=123"));
        when(presigned.expiration()).thenReturn(Instant.now().plus(Duration.ofMinutes(10)));
        when(s3Presigner.presignPutObject(any(PutObjectPresignRequest.class))).thenReturn(presigned);
    }

    @Test
    void generatePresignedUploadUrl_success_userAvatar() throws Exception {
        mockPresignerSuccess();

        PresignedUploadRequest request = PresignedUploadRequest.builder()
                .targetType(UploadTargetType.USER_AVATAR)
                .fileName("profile.JPG")
                .contentType("image/jpeg")
                .fileSize(2 * 1024 * 1024L)
                .build();

        PresignedUploadResponse response = storageService.generatePresignedUploadUrl(42L, request);

        assertThat(response).isNotNull();
        assertThat(response.getUploadUrl()).contains("https://dummy.r2.cloudflarestorage.com");
        assertThat(response.getHttpMethod()).isEqualTo("PUT");
        assertThat(response.getObjectKey()).startsWith("avatars/users/42/").endsWith(".jpg");
        assertThat(response.getPublicUrl()).isEqualTo("https://cdn.vietlineage.vn/" + response.getObjectKey());
        assertThat(response.getRequiredHeaders()).containsEntry("Content-Type", "image/jpeg");
        verify(s3Presigner).presignPutObject(any(PutObjectPresignRequest.class));
    }

    @Test
    void generatePresignedUploadUrl_success_mediaAssetWebp() throws Exception {
        mockPresignerSuccess();

        PresignedUploadRequest request = PresignedUploadRequest.builder()
                .targetType(UploadTargetType.MEDIA_ASSET)
                .fileName("family_photo.webp")
                .contentType("image/webp")
                .fileSize(10 * 1024 * 1024L)
                .build();

        PresignedUploadResponse response = storageService.generatePresignedUploadUrl(100L, request);

        assertThat(response).isNotNull();
        assertThat(response.getObjectKey()).startsWith("media/100/").endsWith(".webp");
        assertThat(response.getPublicUrl()).isEqualTo("https://cdn.vietlineage.vn/" + response.getObjectKey());
        assertThat(response.getRequiredHeaders()).containsEntry("Content-Type", "image/webp");
    }

    @Test
    void generatePresignedUploadUrl_unsupportedMimeTypes_rejected() {
        String[] rejectedMimes = {"image/svg+xml", "application/pdf", "text/html", "application/javascript", "image/bmp"};

        for (String mime : rejectedMimes) {
            PresignedUploadRequest request = PresignedUploadRequest.builder()
                    .targetType(UploadTargetType.USER_AVATAR)
                    .fileName("exploit.svg")
                    .contentType(mime)
                    .fileSize(1024L)
                    .build();

            assertThatThrownBy(() -> storageService.generatePresignedUploadUrl(1L, request))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("Unsupported image type");
        }

        verify(s3Presigner, never()).presignPutObject(any(PutObjectPresignRequest.class));
    }

    @Test
    void generatePresignedUploadUrl_fileSizeExceeded_rejected() {
        PresignedUploadRequest request = PresignedUploadRequest.builder()
                .targetType(UploadTargetType.USER_AVATAR)
                .fileName("large.png")
                .contentType("image/png")
                .fileSize(6 * 1024 * 1024L) // 6MB > 5MB limit for USER_AVATAR
                .build();

        assertThatThrownBy(() -> storageService.generatePresignedUploadUrl(1L, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("exceeds maximum allowed");

        verify(s3Presigner, never()).presignPutObject(any(PutObjectPresignRequest.class));
    }

    @Test
    void generatePresignedUploadUrl_unconfigured_throwsServiceUnavailable() {
        S3StorageServiceImpl unconfigured = new S3StorageServiceImpl(
                s3Presigner,
                "",
                "",
                "auto",
                "",
                "",
                "",
                10, mock(PrivateMediaObjects.class)
        );

        PresignedUploadRequest request = PresignedUploadRequest.builder()
                .targetType(UploadTargetType.USER_AVATAR)
                .fileName("test.jpg")
                .contentType("image/jpeg")
                .fileSize(1024L)
                .build();

        assertThatThrownBy(() -> unconfigured.generatePresignedUploadUrl(1L, request))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("Storage service is not configured");

        verify(s3Presigner, never()).presignPutObject(any(PutObjectPresignRequest.class));
    }

    @Test
    void generatePresignedUploadUrl_nullUserId_throwsBadRequest() {
        PresignedUploadRequest request = PresignedUploadRequest.builder()
                .targetType(UploadTargetType.USER_AVATAR)
                .fileName("test.jpg")
                .contentType("image/jpeg")
                .fileSize(1024L)
                .build();

        assertThatThrownBy(() -> storageService.generatePresignedUploadUrl(null, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("User ID is required");
    }

    @Test
    void generatePresignedUploadUrl_fallbackPublicUrl_withoutCdnDomain() throws Exception {
        mockPresignerSuccess();

        S3StorageServiceImpl noCdnService = new S3StorageServiceImpl(
                s3Presigner,
                "vietlineage-media",
                "https://r2.example.com",
                "auto",
                "dummy-key",
                "dummy-secret",
                null,
                10, mock(PrivateMediaObjects.class)
        );

        PresignedUploadRequest request = PresignedUploadRequest.builder()
                .targetType(UploadTargetType.CLAN_AVATAR)
                .fileName("clan.png")
                .contentType("image/png")
                .fileSize(500L)
                .build();

        PresignedUploadResponse response = noCdnService.generatePresignedUploadUrl(5L, request);

        assertThat(response.getPublicUrl()).isEqualTo("https://r2.example.com/vietlineage-media/" + response.getObjectKey());
    }

    @Test
    void mediaAssetDownload_signsOnlyMatchingBucketAndUploader() throws Exception {
        String key = "media/42/2026-11/3a10aa3f-7de7-4cdc-9a8f-fd4613778bd7.png";
        PresignedGetObjectRequest presigned = mock(PresignedGetObjectRequest.class);
        when(presigned.url()).thenReturn(new URL("https://dummy.r2.cloudflarestorage.com/signed"));
        when(presigned.expiration()).thenReturn(Instant.now().plus(Duration.ofMinutes(10)));
        when(s3Presigner.presignGetObject(any(GetObjectPresignRequest.class))).thenReturn(presigned);

        var result = storageService.mediaAssetDownload("https://cdn.vietlineage.vn/" + key, 42L);
        assertThat(result.httpMethod()).isEqualTo("GET");
        assertThat(result.url()).endsWith("/signed");
        ArgumentCaptor<GetObjectPresignRequest> request = ArgumentCaptor.forClass(GetObjectPresignRequest.class);
        verify(s3Presigner).presignGetObject(request.capture());
        assertThat(request.getValue().getObjectRequest().bucket()).isEqualTo("vietlineage-media");
        assertThat(request.getValue().getObjectRequest().key()).isEqualTo(key);

        assertThat(storageService.mediaAssetDownload("https://cdn.vietlineage.vn/" + key, 7L)).isNull();
        assertThat(storageService.mediaAssetDownload("https://elsewhere.example/" + key, 42L)).isNull();
        assertThat(storageService.mediaAssetDownload("https://cdn.vietlineage.vn/" + key + "?x=1", 42L)).isNull();
        verify(s3Presigner).presignGetObject(any(GetObjectPresignRequest.class));
    }
}

