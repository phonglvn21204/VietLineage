package com.company.project.module.familytree.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ServiceUnavailableException;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketVersioningStatus;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteMarkerEntry;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetBucketVersioningRequest;
import software.amazon.awssdk.services.s3.model.GetBucketVersioningResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsRequest;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsResponse;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.ObjectVersion;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.util.Locale;
import java.util.UUID;

class PrivateEvidenceFileStorageTest {
    private final S3Client client = mock(S3Client.class);
    private final S3Presigner signer =
            S3Presigner.builder()
                    .region(Region.US_EAST_1)
                    .credentialsProvider(
                            StaticCredentialsProvider.create(
                                    AwsBasicCredentials.create("test-access", "test-secret")))
                    .build();
    private final String key = "evidence/12/" + UUID.randomUUID() + ".pdf";

    private PrivateEvidenceFileStorage storage(boolean confirmed, String bucket) {
        return new PrivateEvidenceFileStorage(
                signer, client, bucket, "public", "test-access", "test-secret", confirmed);
    }

    @Test
    void signingUsesPrivateBucketAndShortExpiryWithoutNetwork() {
        var storage = storage(true, "private-evidence");
        var download = storage.download(key);
        assertThat(download.url())
                .contains("private-evidence")
                .contains("X-Amz-Expires=60")
                .contains("response-content-disposition=attachment");
        var upload =
                storage.upload(
                        key.replace("evidence/", "evidence-pending/"), "application/pdf", 100);
        assertThat(upload.url()).contains("X-Amz-Expires=300");
        assertThat(upload.requiredHeaders()).containsEntry("content-type", "application/pdf");
        assertThat(
                        upload.requiredHeaders().keySet().stream()
                                .map(name -> name.toLowerCase(Locale.ROOT))
                                .distinct()
                                .count())
                .isEqualTo(upload.requiredHeaders().size());
        verifyNoInteractions(client);
    }

    @Test
    void publicOrUnconfirmedBucketFailsClosed() {
        assertThatThrownBy(() -> storage(false, "private-evidence").download(key))
                .isInstanceOf(ServiceUnavailableException.class);
        assertThatThrownBy(() -> storage(true, "public").upload(key, "application/pdf", 100))
                .isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    void actualMetadataMustMatchBeforeVerification() {
        when(client.headObject(any(HeadObjectRequest.class)))
                .thenReturn(
                        HeadObjectResponse.builder()
                                .contentLength(100L)
                                .contentType("application/pdf")
                                .eTag("\"test-etag\"")
                                .build());
        var sealed = storage(true, "private-evidence").verify(key, "application/pdf", 100);
        assertThat(sealed).isNotEqualTo(key);
        verify(client)
                .copyObject(
                        argThat(
                                (CopyObjectRequest r) ->
                                        r.copySource().equals("private-evidence/" + key)
                                                && r.copySourceIfMatch().equals("\"test-etag\"")
                                                && r.key().equals(sealed)));
        assertThatThrownBy(
                        () -> storage(true, "private-evidence").verify(key, "application/pdf", 101))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void arbitraryKeysRejectedAndUpstreamErrorsSanitized() {
        assertThatThrownBy(() -> storage(true, "private-evidence").download("../other"))
                .isInstanceOf(BadRequestException.class);
        when(client.headObject(any(HeadObjectRequest.class)))
                .thenThrow(new RuntimeException("sensitive upstream URI"));
        assertThatThrownBy(
                        () -> storage(true, "private-evidence").verify(key, "application/pdf", 100))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageNotContaining("sensitive");
    }

    @Test
    void deletionRemovesEveryVersionAndDeleteMarkerInBothOwnedPrefixes() {
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class)))
                .thenReturn(
                        GetBucketVersioningResponse.builder()
                                .status(BucketVersioningStatus.SUSPENDED)
                                .build());
        when(client.listObjectVersions(any(ListObjectVersionsRequest.class)))
                .thenAnswer(
                        inv -> {
                            var r = inv.getArgument(0, ListObjectVersionsRequest.class);
                            return ListObjectVersionsResponse.builder()
                                    .versions(
                                            ObjectVersion.builder()
                                                    .key(r.prefix() + "document.pdf")
                                                    .versionId("old-version")
                                                    .build())
                                    .deleteMarkers(
                                            DeleteMarkerEntry.builder()
                                                    .key(r.prefix() + "document.pdf")
                                                    .versionId("marker-version")
                                                    .build())
                                    .isTruncated(false)
                                    .build();
                        });
        storage(true, "private-evidence").purgeEvidence(12L);
        var deleted = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(client, times(4)).deleteObject(deleted.capture());
        assertThat(deleted.getAllValues())
                .allSatisfy(
                        r -> {
                            assertThat(r.bucket()).isEqualTo("private-evidence");
                            assertThat(r.key()).matches("evidence(-pending)?/12/document.pdf");
                            assertThat(r.versionId()).isIn("old-version", "marker-version");
                        });
        verify(client, never()).listObjectsV2(any(ListObjectsV2Request.class));
    }

    @Test
    void deletionDoesNotClaimSuccessWhenVersionStateOrPaginationIsUnknown() {
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class)))
                .thenReturn(GetBucketVersioningResponse.builder().build());
        when(client.listObjectsV2(any(ListObjectsV2Request.class)))
                .thenReturn(ListObjectsV2Response.builder().isTruncated(true).build());
        assertThatThrownBy(() -> storage(true, "private-evidence").purgeEvidence(12L))
                .isInstanceOf(ServiceUnavailableException.class);
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class)))
                .thenReturn(
                        GetBucketVersioningResponse.builder().status("UNRECOGNIZED_STATE").build());
        assertThatThrownBy(() -> storage(true, "private-evidence").purgeEvidence(12L))
                .isInstanceOf(ServiceUnavailableException.class);
        verify(client, never()).deleteObject(any(DeleteObjectRequest.class));
    }
}
