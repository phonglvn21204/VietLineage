package com.company.project.module.media;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.media.dto.request.CreateMediaAssetRequest;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.exception.MediaException;
import com.company.project.module.media.validator.MediaInputValidator;
import org.junit.jupiter.api.Test;

class MediaInputValidatorDecisionBoundaryTest {
    private final MediaInputValidator validator = new MediaInputValidator();

    @Test
    void uploadRejectsNullZeroNegativeAndOversizedFileSize() {
        assertUploadInvalid(request(null, "https://example.test/a", null, MediaType.IMAGE, "image/png"));
        assertUploadInvalid(request(0L, "https://example.test/a", null, MediaType.IMAGE, "image/png"));
        assertUploadInvalid(request(-1L, "https://example.test/a", null, MediaType.IMAGE, "image/png"));
        assertUploadInvalid(request(MediaInputValidator.MAX_FILE_SIZE + 1, "https://example.test/a", null, MediaType.IMAGE, "image/png"));
    }

    @Test
    void uploadRequiresHttpUrlAndValidOptionalThumbnail() {
        assertUploadInvalid(request(1L, null, null, MediaType.IMAGE, "image/png"));
        assertUploadInvalid(request(1L, "ftp://example.test/a", null, MediaType.IMAGE, "image/png"));
        assertUploadInvalid(request(1L, "https://example.test/a", "file:///tmp/a", MediaType.IMAGE, "image/png"));

        validator.validateAssetUpload(request(1L, "HTTP://example.test/a", "", MediaType.IMAGE, "IMAGE/PNG"));
        validator.validateAssetUpload(request(MediaInputValidator.MAX_FILE_SIZE, " https://example.test/a ", "https://example.test/t", MediaType.IMAGE, "image/png"));
    }

    @Test
    void mimeAllowlistIsSpecificPerMediaTypeAndOtherAllowsNonblankMime() {
        validator.validateMimeType(MediaType.IMAGE, " image/jpeg ");
        validator.validateMimeType(MediaType.VIDEO, "video/mp4");
        validator.validateMimeType(MediaType.AUDIO, "audio/mpeg");
        validator.validateMimeType(MediaType.DOCUMENT, "application/pdf");
        validator.validateMimeType(MediaType.OTHER, "application/octet-stream");

        assertMimeInvalid(MediaType.IMAGE, null);
        assertMimeInvalid(MediaType.IMAGE, " ");
        assertMimeInvalid(MediaType.IMAGE, "video/mp4");
        assertMimeInvalid(MediaType.VIDEO, "image/png");
        assertMimeInvalid(MediaType.AUDIO, "application/pdf");
        assertMimeInvalid(MediaType.DOCUMENT, "image/jpeg");
    }

    @Test
    void urlValidationHandlesNullSchemesCaseAndWhitespace() {
        assertThat(MediaInputValidator.isValidUrl(null)).isFalse();
        assertThat(MediaInputValidator.isValidUrl("ftp://example.test")).isFalse();
        assertThat(MediaInputValidator.isValidUrl("HTTP://example.test")).isTrue();
        assertThat(MediaInputValidator.isValidUrl(" https://example.test ")).isTrue();
    }

    private CreateMediaAssetRequest request(Long size, String url, String thumbnail, MediaType type, String mime) {
        CreateMediaAssetRequest request = new CreateMediaAssetRequest();
        request.setFileSize(size);
        request.setFileUrl(url);
        request.setThumbnailUrl(thumbnail);
        request.setMediaType(type);
        request.setMimeType(mime);
        return request;
    }

    private void assertUploadInvalid(CreateMediaAssetRequest request) {
        assertThatThrownBy(() -> validator.validateAssetUpload(request)).isInstanceOf(MediaException.class);
    }

    private void assertMimeInvalid(MediaType type, String mime) {
        assertThatThrownBy(() -> validator.validateMimeType(type, mime)).isInstanceOf(MediaException.class);
    }
}
