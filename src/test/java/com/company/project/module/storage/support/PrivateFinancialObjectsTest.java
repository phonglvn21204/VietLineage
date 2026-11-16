package com.company.project.module.storage.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.BusinessException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseInputStream;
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

class PrivateFinancialObjectsTest {
    private static final String SOURCE =
            "private/donation/pending/1/00000000-0000-0000-0000-000000000001";
    private static final String TARGET =
            "private/donation/sealed/1/00000000-0000-0000-0000-000000000002";
    private static final byte[] PNG = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
    private S3Client client;
    private S3Presigner signer;
    private PrivateFinancialObjects storage;

    @BeforeEach
    void setup() {
        client = mock(S3Client.class);
        signer =
                S3Presigner.builder()
                        .region(Region.US_EAST_1)
                        .endpointOverride(URI.create("https://s3.invalid"))
                        .credentialsProvider(
                                StaticCredentialsProvider.create(
                                        AwsBasicCredentials.create("test", "test")))
                        .build();
        storage =
                new PrivateFinancialObjects(
                        client, signer, "private-test", "public-test", "test", "test", true);
    }

    @AfterEach
    void close() {
        signer.close();
    }

    @Test
    void uploadedObjectIsCheckedAndConditionallySealedInSameScope() {
        object(PNG);
        assertThat(storage.seal(SOURCE, TARGET, "image/png", PNG.length)).isEqualTo(TARGET);
        var copy = ArgumentCaptor.forClass(CopyObjectRequest.class);
        verify(client).copyObject(copy.capture());
        assertThat(copy.getValue().copySourceIfMatch()).isEqualTo("revision-one");
        assertThat(copy.getValue().bucket()).isEqualTo("private-test");
        assertThat(copy.getValue().key()).isEqualTo(TARGET);
    }

    @Test
    void forgedMimeOrTruncatedBodyCannotBecomeEvidence() {
        object("not-a-png".getBytes());
        assertThatThrownBy(() -> storage.seal(SOURCE, TARGET, "image/png", 9))
                .isInstanceOf(BusinessException.class);
        verify(client, never()).copyObject(any(CopyObjectRequest.class));
    }

    @Test
    void crossDonationOrDomainSealIsRejectedBeforeNetwork() {
        assertThatThrownBy(() -> storage.seal(SOURCE, TARGET.replace("/1/", "/2/"), "image/png", 8))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(
                        () ->
                                storage.seal(
                                        SOURCE,
                                        TARGET.replace("/donation/", "/event-finance/"),
                                        "image/png",
                                        8))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(client);
    }

    @Test
    void uploadAndDownloadCapabilitiesStayPrivateAndShortLived() {
        var put = storage.upload(SOURCE, "image/png", 8);
        assertThat(put.url())
                .contains("private-test", "X-Amz-Expires=300")
                .doesNotContain("public-test");
        assertThat(put.requiredHeaders()).containsEntry("content-type", "image/png");
        var get = storage.download(TARGET);
        assertThat(get.url())
                .contains("X-Amz-Expires=60", "response-content-disposition=attachment");
        assertThatThrownBy(() -> storage.upload(TARGET, "image/png", 8))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> storage.download(SOURCE)).isInstanceOf(BadRequestException.class);
        verifyNoInteractions(client);
    }

    @Test
    void unconfirmedOrPublicBucketNeverEnablesFinancialStorage() {
        assertThat(
                        new PrivateFinancialObjects(
                                        client,
                                        signer,
                                        "private-test",
                                        "public-test",
                                        "x",
                                        "y",
                                        false)
                                .available())
                .isFalse();
        var unsafe =
                new PrivateFinancialObjects(
                        client, signer, "public-test", "public-test", "x", "y", true);
        assertThat(unsafe.available()).isFalse();
        assertThatThrownBy(() -> unsafe.upload(SOURCE, "image/png", 8))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(client);
    }

    @Test
    void oversizedOrUnsupportedUploadsAreRejectedBeforeSigning() {
        assertThatThrownBy(() -> storage.upload(SOURCE, "image/png", 5242881))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> storage.upload(SOURCE, "text/html", 8))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(client);
    }

    private void object(byte[] bytes) {
        when(client.headObject(any(HeadObjectRequest.class)))
                .thenReturn(
                        HeadObjectResponse.builder()
                                .contentLength((long) bytes.length)
                                .contentType("image/png")
                                .eTag("revision-one")
                                .build());
        when(client.getObject(any(GetObjectRequest.class)))
                .thenReturn(
                        new ResponseInputStream<>(
                                GetObjectResponse.builder().build(),
                                new ByteArrayInputStream(bytes)));
    }
}
