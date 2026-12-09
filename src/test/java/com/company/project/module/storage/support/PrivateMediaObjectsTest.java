package com.company.project.module.storage.support;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ServiceUnavailableException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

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

class PrivateMediaObjectsTest {
    private static final String SOURCE = "event-media-pending/1/00000000-0000-0000-0000-000000000001.png";
    private static final String TARGET = "event-media/1/00000000-0000-0000-0000-000000000002.png";
    private S3Client client;
    private S3Presigner signer;
    private PrivateMediaObjects storage;

    @BeforeEach
    void setup() {
        client = mock(S3Client.class);
        // Offline signing only: fake credentials and an unreachable, reserved example domain.
        signer = S3Presigner.builder().region(Region.US_EAST_1).endpointOverride(URI.create("https://s3.invalid"))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test"))).build();
        storage = new PrivateMediaObjects(signer, client, "private-test", "public-test", "test", "test", true);
    }

    @AfterEach
    void close() {
        signer.close();
    }

    @Test
    void uploadSignsSizeMimeAndFiveMinutePrivatePutOnly() {
        var result = storage.upload(SOURCE, "image/png", 12);
        assertThat(result.httpMethod()).isEqualTo("PUT");
        assertThat(result.url()).contains("private-test", "X-Amz-Expires=300").doesNotContain("public-test");
        assertThat(result.requiredHeaders()).containsEntry("content-type", "image/png");
        assertThat(result.requiredHeaders().keySet().stream().filter(k -> k.equalsIgnoreCase("content-type")).count()).isEqualTo(1);
        assertThat(result.requiredHeaders().keySet()).anyMatch(k -> k.equalsIgnoreCase("content-length"));
        assertThat(result.expiresAt()).isBetween(Instant.now().plusSeconds(295), Instant.now().plusSeconds(301));
        verifyNoInteractions(client);
    }

    @Test
    void successionUsesSeparateNamespaceAndAllowsPdfWithConditionalSealing() {
        String pending = SOURCE.replace("event-media-pending/", "succession-pending/").replace(".png", ".pdf");
        String sealed = TARGET.replace("event-media/", "succession-evidence/").replace(".png", ".pdf");
        assertThat(storage.uploadSuccession(pending, "application/pdf", 12).url()).contains("X-Amz-Expires=300", "private-test");
        when(client.headObject(any(HeadObjectRequest.class))).thenReturn(head(12, "application/pdf", "proof-etag"));
        assertThat(storage.sealSuccession(pending, sealed, "application/pdf", 12)).isEqualTo(sealed);
        var copy = ArgumentCaptor.forClass(CopyObjectRequest.class);
        verify(client).copyObject(copy.capture());
        assertThat(copy.getValue().copySourceIfMatch()).isEqualTo("proof-etag");
        assertThat(storage.downloadSuccession(sealed).url()).contains("X-Amz-Expires=60", "response-content-disposition=attachment");
        assertThatThrownBy(() -> storage.upload(pending, "application/pdf", 12)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> storage.uploadSuccession(SOURCE, "image/png", 12)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> storage.sealSuccession(pending, sealed.replace("/1/", "/2/"), "application/pdf", 12))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void downloadSignsOnlySealedKeyWithAttachmentForSixtySeconds() {
        var result = storage.download(TARGET);
        assertThat(result.httpMethod()).isEqualTo("GET");
        assertThat(result.url()).contains("X-Amz-Expires=60", "response-content-disposition=attachment");
        assertThat(result.requiredHeaders()).isEmpty();
        verifyNoInteractions(client);
    }

    @Test
    void sealUsesObservedEtagAndChecksBothObjects() {
        when(client.headObject(any(HeadObjectRequest.class))).thenReturn(head(12, "image/png", "etag"));
        assertThat(storage.seal(SOURCE, TARGET, "image/png", 12)).isEqualTo(TARGET);
        var copy = ArgumentCaptor.forClass(CopyObjectRequest.class);
        verify(client).copyObject(copy.capture());
        assertThat(copy.getValue().copySourceIfMatch()).isEqualTo("etag");
        assertThat(copy.getValue().key()).isEqualTo(TARGET);
        assertThat(copy.getValue().copySource()).isEqualTo("private-test/" + SOURCE);
        assertThat(copy.getValue().bucket()).isEqualTo("private-test");
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 11, 13, 20971521})
    void wrongActualSizeDoesNotCopy(long size) {
        when(client.headObject(any(HeadObjectRequest.class))).thenReturn(head(size, "image/png", "etag"));
        assertThatThrownBy(() -> storage.seal(SOURCE, TARGET, "image/png", 12)).isInstanceOf(BusinessException.class)
                .hasMessage("Uploaded file metadata differs");
        verify(client, never()).copyObject(any(CopyObjectRequest.class));
    }

    @Test
    void wrongMimeDoesNotCopy() {
        when(client.headObject(any(HeadObjectRequest.class))).thenReturn(head(12, "application/pdf", "etag"));
        assertThatThrownBy(() -> storage.seal(SOURCE, TARGET, "image/png", 12)).isInstanceOf(BusinessException.class);
        verify(client, never()).copyObject(any(CopyObjectRequest.class));
    }

    @Test
    void conditionalCopyFailureIsSanitizedAndCannotFinalize() {
        when(client.headObject(any(HeadObjectRequest.class))).thenReturn(head(12, "image/png", "etag"));
        when(client.copyObject(any(CopyObjectRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(412).message("sensitive provider detail").build());
        assertThatThrownBy(() -> storage.seal(SOURCE, TARGET, "image/png", 12))
                .isInstanceOf(ServiceUnavailableException.class).hasMessage("Private media storage is unavailable");
    }

    @Test
    void missingEtagAndBadSealedMetadataFailClosed() {
        when(client.headObject(any(HeadObjectRequest.class))).thenReturn(head(12, "image/png", ""));
        assertThatThrownBy(() -> storage.seal(SOURCE, TARGET, "image/png", 12)).isInstanceOf(ServiceUnavailableException.class);
        verify(client, never()).copyObject(any(CopyObjectRequest.class));
        when(client.headObject(any(HeadObjectRequest.class)))
                .thenReturn(head(12, "image/png", "etag"), head(13, "image/png", "etag"));
        assertThatThrownBy(() -> storage.seal(SOURCE, TARGET, "image/png", 12)).isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    void privateBucketMustBeConfirmedDistinctAndConfigured() {
        for (PrivateMediaObjects unavailable : new PrivateMediaObjects[] {
                new PrivateMediaObjects(signer, client, "private-test", "public-test", "test", "test", false),
                new PrivateMediaObjects(signer, client, "public-test", "public-test", "test", "test", true),
                new PrivateMediaObjects(signer, client, "", "public-test", "test", "test", true),
                new PrivateMediaObjects(signer, client, "private-test", "public-test", "", "", true)}) {
            assertThatThrownBy(() -> unavailable.upload(SOURCE, "image/png", 12)).isInstanceOf(ServiceUnavailableException.class);
        }
        verifyNoInteractions(client);
    }

    @ParameterizedTest
    @ValueSource(strings = {"../arbitrary", "event-media-pending/0/00000000-0000-0000-0000-000000000001.png",
            "event-media-pending/1/client.png", "event-media-pending/1/00000000-0000-0000-0000-000000000001.svg"})
    void invalidKeysFailBeforeProvider(String key) {
        assertThatThrownBy(() -> storage.upload(key, "image/png", 12)).isInstanceOf(BadRequestException.class);
        verifyNoInteractions(client);
    }

    @Test
    void sealedKeyCannotBeUsedForPutAndPendingCannotBeDownloadedOrCopiedAcrossEvents() {
        assertThatThrownBy(() -> storage.upload(TARGET, "image/png", 12)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> storage.download(SOURCE)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> storage.seal(SOURCE, TARGET.replace("/1/", "/2/"), "image/png", 12))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(client);
    }

    private HeadObjectResponse head(long size, String mime, String etag) {
        return HeadObjectResponse.builder().contentLength(size).contentType(mime).eTag(etag).build();
    }
}
