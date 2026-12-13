package com.company.project.module.restoration.service.impl;

import com.company.project.module.restoration.exception.RestorationException;
import java.io.ByteArrayInputStream;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class S3RestorationStorageTest {
    private final S3Client client = mock(S3Client.class);
    private final S3Presigner signer = mock(S3Presigner.class);
    private final S3RestorationStorage storage = new S3RestorationStorage(client, signer, "private-test", "public-test",
            "test-access", "test-secret", true);

    @Test
    void refusesPublicBucketAndUnconfirmedPrivateBucket() {
        var same = new S3RestorationStorage(client, signer, "shared", "shared", "a", "b", true);
        var unconfirmed = new S3RestorationStorage(client, signer, "private", "public", "a", "b", false);
        assertThatThrownBy(same::requireReady).isInstanceOf(RestorationException.class);
        assertThatThrownBy(unconfirmed::requireReady).isInstanceOf(RestorationException.class);
        verifyNoInteractions(client, signer);
    }

    @Test
    void refusesForeignAndPendingKeysForDownload() {
        assertThatThrownBy(() -> storage.download("https://external.test/image")).isInstanceOf(RestorationException.class);
        assertThatThrownBy(() -> storage.download("restoration/pending/1/" + UUID.randomUUID())).isInstanceOf(RestorationException.class);
        verifyNoInteractions(client, signer);
    }

    @Test
    void uploadReadPinsEtagAndExactLength() {
        when(client.headObject(any(HeadObjectRequest.class))).thenReturn(HeadObjectResponse.builder()
                .contentLength(3L).contentType("image/png").eTag("etag-v1").build());
        when(client.getObject(any(GetObjectRequest.class))).thenReturn(stream(new byte[]{1, 2, 3}, 3));
        assertThat(storage.readUpload("restoration/pending/1/" + UUID.randomUUID(), "image/png", 3))
                .containsExactly(1, 2, 3);
        var request = ArgumentCaptor.forClass(GetObjectRequest.class);
        verify(client).getObject(request.capture());
        assertThat(request.getValue().ifMatch()).isEqualTo("etag-v1");
        assertThat(request.getValue().bucket()).isEqualTo("private-test");
    }

    @Test
    void rejectsStreamThatDisagreesWithDeclaredLength() {
        when(client.getObject(any(GetObjectRequest.class))).thenReturn(stream(new byte[]{1, 2, 3}, 2));
        assertThatThrownBy(() -> storage.read("restoration/result/1/" + UUID.randomUUID()))
                .isInstanceOf(RestorationException.class);
    }

    @Test
    void immutableWritesUseConditionalPut() {
        storage.write("restoration/result/1/" + UUID.randomUUID(), new byte[]{1}, "image/png");
        var request = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(client).putObject(request.capture(), any(RequestBody.class));
        assertThat(request.getValue().overrideConfiguration().orElseThrow().headers().get("If-None-Match")).containsExactly("*");
    }

    @Test
    void conditionalConflictOnlyAcceptsIdenticalExistingBytes() {
        when(client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenThrow(S3Exception.builder().statusCode(412).build());
        when(client.getObject(any(GetObjectRequest.class))).thenReturn(stream(new byte[]{1}, 1), stream(new byte[]{2}, 1));
        String key = "restoration/result/1/" + UUID.randomUUID();
        storage.write(key, new byte[]{1}, "image/png");
        assertThatThrownBy(() -> storage.write(key, new byte[]{1}, "image/png"))
                .isInstanceOf(RestorationException.class);
    }

    @Test
    void privateStorageNeedsBucketAndCredentials() {
        for (String[] values : new String[][]{{"", "public", "access", "secret"},
                {"private", "public", "", "secret"}, {"private", "public", "access", ""}}) {
            var candidate = new S3RestorationStorage(client, signer, values[0], values[1], values[2], values[3], true);
            assertThatThrownBy(candidate::requireReady).isInstanceOf(RestorationException.class);
        }
    }

    @Test
    void uploadHeadMustMatchDeclaredLengthTypeAndEtag() {
        String key = "restoration/pending/1/" + UUID.randomUUID();
        for (HeadObjectResponse head : new HeadObjectResponse[]{
                HeadObjectResponse.builder().contentType("image/png").eTag("etag").build(),
                HeadObjectResponse.builder().contentLength(2L).contentType("image/png").eTag("etag").build(),
                HeadObjectResponse.builder().contentLength(3L).contentType("image/jpeg").eTag("etag").build(),
                HeadObjectResponse.builder().contentLength(3L).contentType("image/png").build()}) {
            when(client.headObject(any(HeadObjectRequest.class))).thenReturn(head);
            assertThatThrownBy(() -> storage.readUpload(key, "image/png", 3)).isInstanceOf(RestorationException.class);
        }
        when(client.headObject(any(HeadObjectRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(503).build());
        assertThatThrownBy(() -> storage.readUpload(key, "image/png", 3)).isInstanceOf(RestorationException.class);
    }

    @Test
    void readDistinguishesMissingObjectFromStorageFailure() {
        String key = "restoration/result/1/" + UUID.randomUUID();
        when(client.getObject(any(GetObjectRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(404).build())
                .thenThrow(S3Exception.builder().statusCode(503).build());
        assertThat(storage.read(key)).isEmpty();
        assertThatThrownBy(() -> storage.read(key)).isInstanceOf(RestorationException.class);
    }

    @Test
    void streamLengthMustBePositiveWithinOutputBound() {
        String key = "restoration/result/1/" + UUID.randomUUID();
        for (long size : new long[]{0, -1, 100000000}) {
            when(client.getObject(any(GetObjectRequest.class))).thenReturn(stream(new byte[]{1}, size));
            assertThatThrownBy(() -> storage.read(key)).isInstanceOf(RestorationException.class);
        }
    }

    @Test
    void signingAndWriteFailuresAreUnavailable() {
        String pending = "restoration/pending/1/" + UUID.randomUUID();
        String result = "restoration/result/1/" + UUID.randomUUID();
        assertThatThrownBy(() -> storage.upload(pending, "image/png", 3))
                .isInstanceOf(RestorationException.class);
        assertThatThrownBy(() -> storage.download(result))
                .isInstanceOf(RestorationException.class);
        when(client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenThrow(S3Exception.builder().statusCode(503).build());
        assertThatThrownBy(() -> storage.write(result, new byte[]{1}, "image/png"))
                .isInstanceOf(RestorationException.class);
    }

    @Test
    void writesRejectEmptyAndOversizedResultsBeforeCallingS3() {
        String key = "restoration/result/1/" + UUID.randomUUID();
        assertThatThrownBy(() -> storage.write(key, new byte[0], "image/png"))
                .isInstanceOf(RestorationException.class);
        assertThatThrownBy(() -> storage.write(key, new byte[com.company.project.module.restoration.validator.RestorationInput.OUTPUT_BYTES + 1], "image/png"))
                .isInstanceOf(RestorationException.class);
        verifyNoInteractions(client, signer);
    }

    @Test
    void resultReadRejectsMalformedKeysBeforeStorageAccess() {
        for (String key : new String[]{null, "restoration/result/0/" + UUID.randomUUID(),
                "restoration/source/1/not-a-uuid", "restoration/pending/1/" + UUID.randomUUID()}) {
            assertThatThrownBy(() -> storage.read(key)).isInstanceOf(RestorationException.class);
        }
        verifyNoInteractions(client, signer);
    }

    private ResponseInputStream<GetObjectResponse> stream(byte[] bytes, long size) {
        return new ResponseInputStream<>(GetObjectResponse.builder().contentLength(size).build(), new ByteArrayInputStream(bytes));
    }
}
