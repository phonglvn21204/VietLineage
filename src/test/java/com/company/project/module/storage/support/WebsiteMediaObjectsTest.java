package com.company.project.module.storage.support;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WebsiteMediaObjectsTest {
    private static final String SOURCE_PNG = "website-media-pending/1/00000000-0000-0000-0000-000000000001.png";
    private static final String TARGET_PNG = "website-media/1/00000000-0000-0000-0000-000000000002.png";
    private static final String SOURCE_PDF = "website-media-pending/1/00000000-0000-0000-0000-000000000003.pdf";
    private static final String TARGET_PDF = "website-media/1/00000000-0000-0000-0000-000000000004.pdf";
    private static final String SOURCE_MP4 = "website-media-pending/1/00000000-0000-0000-0000-000000000005.mp4";
    private static final String TARGET_MP4 = "website-media/1/00000000-0000-0000-0000-000000000006.mp4";

    private S3Client client;
    private S3Presigner signer;
    private WebsiteMediaObjects storage;

    @BeforeEach
    void setup() {
        client = mock(S3Client.class);
        signer = S3Presigner.builder()
                .region(Region.US_EAST_1)
                .endpointOverride(URI.create("https://s3.invalid"))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .build();
        storage = new WebsiteMediaObjects(signer, client, "private-test", "public-test", "test", "test", true);
    }

    @AfterEach
    void close() {
        signer.close();
    }

    @Test
    void uploadSignsPrivateBucketOnlyAndRejectsUnsupportedTypesOrSizes() {
        var result = storage.upload(SOURCE_MP4, "video/mp4", WebsiteMediaPolicy.MAX_VIDEO_BYTES);
        assertThat(result.httpMethod()).isEqualTo("PUT");
        assertThat(result.url()).contains("private-test", "X-Amz-Expires=300").doesNotContain("public-test");
        assertThat(result.requiredHeaders()).containsEntry("content-type", "video/mp4");
        assertThat(result.expiresAt()).isBetween(Instant.now().plusSeconds(295), Instant.now().plusSeconds(301));

        assertThatThrownBy(() -> storage.upload(SOURCE_PNG, "image/gif", 100))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> storage.upload(SOURCE_PNG, "image/png", WebsiteMediaPolicy.MAX_IMAGE_BYTES + 1))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> storage.upload(SOURCE_PDF, "application/pdf", WebsiteMediaPolicy.MAX_PDF_BYTES + 1))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> storage.upload(SOURCE_MP4, "video/mp4", WebsiteMediaPolicy.MAX_VIDEO_BYTES + 1))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(client);
    }

    @ParameterizedTest
    @CsvSource({
            "image/jpeg,true",
            "image/png,true",
            "image/webp,true",
            "application/pdf,true",
            "video/mp4,true",
            "video/webm,true",
            "text/html,false"
    })
    void magicSignaturesVerifySupportedHeaders(String mime, boolean expected) {
        byte[] sample = switch (mime) {
            case "image/jpeg" -> new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00};
            case "image/png" -> new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
            case "image/webp" -> new byte[]{'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'};
            case "application/pdf" -> new byte[]{'%', 'P', 'D', 'F', '-', '1', '.', '7'};
            case "video/mp4" -> new byte[]{0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'm', 'p', '4', '2'};
            case "video/webm" -> new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 0x01};
            default -> "<script>alert(1)</script>".getBytes();
        };
        assertThat(WebsiteMediaPolicy.signature(sample, mime)).isEqualTo(expected);
    }

    @Test
    void sealVerifiesSignatureReadsBoundedRangeAndCopiesConditionally() {
        byte[] pdfHeader = {'%', 'P', 'D', 'F', '-', '1', '.', '7'};
        when(client.headObject(any(HeadObjectRequest.class))).thenReturn(
                HeadObjectResponse.builder().contentLength(512L).contentType("application/pdf").eTag("etag-1").build());
        when(client.getObject(any(GetObjectRequest.class))).thenReturn(
                new ResponseInputStream<>(
                        GetObjectResponse.builder().build(),
                        AbortableInputStream.create(new ByteArrayInputStream(pdfHeader))));

        assertThat(storage.seal(SOURCE_PDF, TARGET_PDF, "application/pdf", 512L)).isEqualTo(TARGET_PDF);

        var getCaptor = ArgumentCaptor.forClass(GetObjectRequest.class);
        verify(client).getObject(getCaptor.capture());
        assertThat(getCaptor.getValue().range()).isEqualTo("bytes=0-63");
        assertThat(getCaptor.getValue().ifMatch()).isEqualTo("etag-1");

        var copyCaptor = ArgumentCaptor.forClass(CopyObjectRequest.class);
        verify(client).copyObject(copyCaptor.capture());
        assertThat(copyCaptor.getValue().copySource()).isEqualTo("private-test/" + SOURCE_PDF);
        assertThat(copyCaptor.getValue().key()).isEqualTo(TARGET_PDF);
        assertThat(copyCaptor.getValue().copySourceIfMatch()).isEqualTo("etag-1");
    }

    @Test
    void sealRejectsForgedHeaderWithoutCopying() {
        byte[] html = "<html>not-a-pdf</html>".getBytes();
        when(client.headObject(any(HeadObjectRequest.class))).thenReturn(
                HeadObjectResponse.builder().contentLength((long) html.length).contentType("application/pdf").eTag("etag-1").build());
        when(client.getObject(any(GetObjectRequest.class))).thenReturn(
                new ResponseInputStream<>(
                        GetObjectResponse.builder().build(),
                        AbortableInputStream.create(new ByteArrayInputStream(html))));

        assertThatThrownBy(() -> storage.seal(SOURCE_PDF, TARGET_PDF, "application/pdf", html.length))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Uploaded website media differs");
        verify(client, never()).copyObject(any(CopyObjectRequest.class));
    }

    @Test
    void downloadSignsSixtySecondUrlWithRequestedDisposition() {
        var inline = storage.download(TARGET_MP4, "video/mp4", true);
        assertThat(inline.httpMethod()).isEqualTo("GET");
        assertThat(inline.url()).contains("X-Amz-Expires=60", "response-content-disposition=inline", "response-content-type=video%2Fmp4");

        var attachment = storage.download(TARGET_PDF, "application/pdf", false);
        assertThat(attachment.url()).contains("X-Amz-Expires=60", "response-content-disposition=attachment");
    }
}
