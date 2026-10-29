package com.company.project.module.media.validator;

import com.company.project.module.media.dto.request.CreateMediaAssetRequest;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.exception.MediaException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MediaInputValidatorTest {

    private MediaInputValidator validator;

    @BeforeEach
    void setUp() {
        validator = new MediaInputValidator();
    }

    @Test
    void validateAssetUpload_validRequest_passes() {
        CreateMediaAssetRequest req = CreateMediaAssetRequest.builder()
                .fileUrl("https://example.com/photo.jpg")
                .thumbnailUrl("https://example.com/thumb.jpg")
                .mediaType(MediaType.IMAGE)
                .mimeType("image/jpeg")
                .fileSize(1024L)
                .build();

        validator.validateAssetUpload(req);
    }

    @Test
    void validateAssetUpload_sizeExceedsLimit_throwsException() {
        CreateMediaAssetRequest req = CreateMediaAssetRequest.builder()
                .fileUrl("https://example.com/photo.jpg")
                .mediaType(MediaType.IMAGE)
                .mimeType("image/jpeg")
                .fileSize(25L * 1024 * 1024)
                .build();

        assertThatThrownBy(() -> validator.validateAssetUpload(req))
                .isInstanceOf(MediaException.class)
                .hasMessageContaining("File size exceeds maximum allowed limit");
    }

    @Test
    void validateAssetUpload_invalidUrl_throwsException() {
        CreateMediaAssetRequest req = CreateMediaAssetRequest.builder()
                .fileUrl("javascript:alert(1)")
                .mediaType(MediaType.IMAGE)
                .mimeType("image/jpeg")
                .fileSize(1024L)
                .build();

        assertThatThrownBy(() -> validator.validateAssetUpload(req))
                .isInstanceOf(MediaException.class)
                .hasMessageContaining("File URL must be a valid HTTP or HTTPS URL");
    }

    @ParameterizedTest
    @ValueSource(strings = {"image/jpeg", "image/png", "image/webp", "image/gif"})
    void validateMimeType_validImages_pass(String mime) {
        validator.validateMimeType(MediaType.IMAGE, mime);
    }

    @ParameterizedTest
    @ValueSource(strings = {"video/mp4", "video/quicktime", "video/webm"})
    void validateMimeType_validVideos_pass(String mime) {
        validator.validateMimeType(MediaType.VIDEO, mime);
    }

    @Test
    void validateMimeType_validDocument_pass() {
        validator.validateMimeType(MediaType.DOCUMENT, "application/pdf");
    }

    @Test
    void validateMimeType_unsupportedMime_throwsException() {
        assertThatThrownBy(() -> validator.validateMimeType(MediaType.IMAGE, "application/json"))
                .isInstanceOf(MediaException.class)
                .hasMessageContaining("Unsupported MIME type");
    }

    @Test
    void isValidUrl_checksCorrectly() {
        assertThat(MediaInputValidator.isValidUrl("https://storage.vietlineage.vn/media/img.jpg")).isTrue();
        assertThat(MediaInputValidator.isValidUrl("http://localhost:8080/test")).isTrue();
        assertThat(MediaInputValidator.isValidUrl("ftp://invalid.com")).isFalse();
        assertThat(MediaInputValidator.isValidUrl("")).isFalse();
        assertThat(MediaInputValidator.isValidUrl(null)).isFalse();
    }
}
