package com.company.project.module.storage.service.impl;

import com.company.project.common.exception.ServiceUnavailableException;
import com.company.project.module.storage.dto.request.PresignedUploadRequest;
import com.company.project.module.storage.enums.UploadTargetType;
import com.company.project.module.storage.support.PrivateMediaObjects;
import java.net.URI;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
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

class S3StorageBoundaryTest {
    private static final String KEY = "media/1/2026-12/00000000-0000-0000-0000-000000000001.png";
    private final S3Presigner signer = mock(S3Presigner.class);
    private final PrivateMediaObjects privateFiles = mock(PrivateMediaObjects.class);
    private final Instant expires = Instant.parse("2026-12-01T00:01:00Z");

    @BeforeEach
    void setup() throws Exception {
        var put = mock(PresignedPutObjectRequest.class);
        when(put.url()).thenReturn(URI.create("https://synthetic.invalid/upload").toURL());
        when(put.expiration()).thenReturn(expires);
        when(signer.presignPutObject(any(PutObjectPresignRequest.class))).thenReturn(put);
        var get = mock(PresignedGetObjectRequest.class);
        when(get.url()).thenReturn(URI.create("https://synthetic.invalid/download").toURL());
        when(get.expiration()).thenReturn(expires);
        when(signer.presignGetObject(any(GetObjectPresignRequest.class))).thenReturn(get);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null-key", "blank-key", "null-secret", "blank-secret", "null-bucket", "blank-bucket"})
    void incompleteConfigurationCannotIssuePublicUploadCapabilities(String missing) {
        var storage = storage(missing.equals("null-bucket") ? null : missing.equals("blank-bucket") ? " " : "synthetic",
                null, null, null, missing.equals("null-key") ? null : missing.equals("blank-key") ? " " : "synthetic-id",
                missing.equals("null-secret") ? null : missing.equals("blank-secret") ? " " : "synthetic-secret", 10);
        assertThatThrownBy(() -> storage.generatePresignedUploadUrl(1L, upload())).isInstanceOf(ServiceUnavailableException.class);
        verify(signer, never()).presignPutObject(any(PutObjectPresignRequest.class));
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL,NULL,NULL,https://synthetic.s3.auto.amazonaws.com/", "NULL,NULL,' ',https://synthetic.s3.auto.amazonaws.com/",
            "https://cdn.synthetic.invalid/,NULL,test-region,https://cdn.synthetic.invalid/",
            "NULL,https://s3.synthetic.invalid/,test-region,https://s3.synthetic.invalid/synthetic/",
            "NULL,'',test-region,https://synthetic.s3.test-region.amazonaws.com/"}, nullValues = "NULL")
    void uploadURLsUseTheConfiguredPublicEndpointAndNormalizeOnlyTheTrailingSlash(String publicBase, String endpoint,
            String region, String expectedPrefix) {
        var storage = storage("synthetic", endpoint, region, publicBase, "synthetic-id", "synthetic-secret", 0);
        var result = storage.generatePresignedUploadUrl(1L, upload());
        assertThat(result.getPublicUrl()).isEqualTo(expectedPrefix + result.getObjectKey());
        assertThat(result.getObjectKey()).startsWith("media/1/").endsWith(".png");
        assertThat(result.getRequiredHeaders()).containsEntry("Content-Type", "image/png");
        var request = ArgumentCaptor.forClass(PutObjectPresignRequest.class);
        verify(signer).presignPutObject(request.capture());
        assertThat(request.getValue().signatureDuration().toMinutes()).isEqualTo(10);
        assertThat(request.getValue().putObjectRequest().bucket()).isEqualTo("synthetic");
        assertThat(request.getValue().putObjectRequest().key()).isEqualTo(result.getObjectKey());
    }

    @ParameterizedTest
    @ValueSource(strings = {"foreign-host", "prefix-lookalike", "other-user", "traversal", "query", "fragment", "null-url", "null-user", "zero-user", "negative-user", "wrong-extension"})
    void aStoredMediaURLCannotSignAnObjectOutsideItsUploaderAndConfiguredNamespace(String defect) {
        var storage = storage("synthetic", "https://s3.synthetic.invalid", "auto", "https://cdn.synthetic.invalid", "synthetic-id", "synthetic-secret", 20);
        String url = "https://cdn.synthetic.invalid/" + KEY;
        Long user = 1L;
        switch (defect) {
            case "foreign-host" -> url = "https://other.synthetic.invalid/" + KEY;
            case "prefix-lookalike" -> url = "https://cdn.synthetic.invalid.attacker.invalid/" + KEY;
            case "other-user" -> user = 2L;
            case "traversal" -> url = "https://cdn.synthetic.invalid/media/1/../private.png";
            case "query" -> url += "?download=1";
            case "fragment" -> url += "#fragment";
            case "null-url" -> url = null;
            case "null-user" -> user = null;
            case "zero-user" -> user = 0L;
            case "negative-user" -> user = -1L;
            case "wrong-extension" -> url = url.replace(".png", ".html");
            default -> throw new IllegalArgumentException(defect);
        }
        assertThat(storage.mediaAssetDownload(url, user)).isNull();
        verify(signer, never()).presignGetObject(any(GetObjectPresignRequest.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"file://synthetic", "https://user@synthetic.invalid", "https://[invalid"})
    void evenConfiguredBasesCannotTurnInvalidSchemesUserInfoOrMalformedURIsIntoDownloadCapabilities(String base) {
        var storage = storage("synthetic", null, "auto", base, "synthetic-id", "synthetic-secret", 10);
        assertThat(storage.mediaAssetDownload(base + "/" + KEY, 1L)).isNull();
        verify(signer, never()).presignGetObject(any(GetObjectPresignRequest.class));
    }

    @ParameterizedTest
    @CsvSource({"public,2,2", "public,20,5", "endpoint,20,5"})
    void validUploaderMediaCapabilitiesUseTheExactKeyAndABoundedDownloadLifetime(String route, int minutes, int expected) {
        var storage = storage("synthetic", "https://s3.synthetic.invalid/", "auto", "https://cdn.synthetic.invalid/",
                "synthetic-id", "synthetic-secret", minutes);
        String base = route.equals("public") ? "https://cdn.synthetic.invalid" : "https://s3.synthetic.invalid/synthetic";
        var result = storage.mediaAssetDownload(base + "/" + KEY, 1L);
        assertThat(result.httpMethod()).isEqualTo("GET");
        assertThat(result.expiresAt()).isEqualTo(expires);
        var request = ArgumentCaptor.forClass(GetObjectPresignRequest.class);
        verify(signer).presignGetObject(request.capture());
        assertThat(request.getValue().getObjectRequest().key()).isEqualTo(KEY);
        assertThat(request.getValue().signatureDuration().toMinutes()).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"configuration", "signer"})
    void recognizedMediaKeysStillRequireAvailableSigningAndReturnSanitizedFailures(String failure) {
        var storage = storage("synthetic", null, "auto", "https://cdn.synthetic.invalid", "synthetic-id",
                failure.equals("configuration") ? null : "synthetic-secret", 10);
        when(signer.presignGetObject(any(GetObjectPresignRequest.class))).thenThrow(new IllegalStateException("SYNTHETIC_PRIVATE_MARKER"));
        assertThatThrownBy(() -> storage.mediaAssetDownload("https://cdn.synthetic.invalid/" + KEY, 1L))
                .isInstanceOf(ServiceUnavailableException.class).hasMessageNotContaining("SYNTHETIC_PRIVATE_MARKER");
    }

    @ParameterizedTest
    @ValueSource(strings = {"upload", "seal", "download"})
    void anAbsentWebsiteMediaAdapterCannotIssueWebsiteCapabilities(String operation) {
        var storage = storage("synthetic", null, "auto", null, "synthetic-id", "synthetic-secret", 10);
        assertThatThrownBy(() -> {
            switch (operation) {
                case "upload" -> storage.websiteMediaUpload("synthetic", "image/png", 10);
                case "seal" -> storage.sealWebsiteMedia("pending", "sealed", "image/png", 10);
                default -> storage.websiteMediaDownload("synthetic", "image/png", false);
            }
        }).isInstanceOf(ServiceUnavailableException.class);
    }

    private PresignedUploadRequest upload() {
        return PresignedUploadRequest.builder().targetType(UploadTargetType.MEDIA_ASSET).fileName("Synthetic image.png")
                .contentType(" image/PNG ").fileSize(100L).build();
    }

    private S3StorageServiceImpl storage(String bucket, String endpoint, String region, String publicBase,
            String key, String secret, int minutes) {
        return new S3StorageServiceImpl(signer, bucket, endpoint, region, key, secret, publicBase, minutes, privateFiles);
    }
}
