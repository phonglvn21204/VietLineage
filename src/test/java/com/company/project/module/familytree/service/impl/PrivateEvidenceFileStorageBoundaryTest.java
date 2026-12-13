package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ServiceUnavailableException;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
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
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PrivateEvidenceFileStorageBoundaryTest {
    private static final String KEY = "evidence-pending/12/00000000-0000-0000-0000-000000000001.pdf";
    private final S3Client client = mock(S3Client.class);
    private final S3Presigner signer = mock(S3Presigner.class);
    private final PrivateEvidenceFileStorage storage = new PrivateEvidenceFileStorage(signer, client, "private", "public", "test", "test", true);

    private HeadObjectResponse head() {
        return HeadObjectResponse.builder().contentLength(100L).contentType("application/pdf").eTag("revision-one").build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"NO_LENGTH", "WRONG_LENGTH", "WRONG_MIME", "NO_ETAG", "COPY_FAILURE", "FINAL_NO_LENGTH", "FINAL_WRONG_LENGTH", "FINAL_WRONG_MIME"})
    void onlyAConsistentConditionalCopyCanBecomeVerifiedEvidence(String scenario) {
        var first = head().toBuilder();
        var last = head().toBuilder();
        switch (scenario) {
            case "NO_LENGTH" -> first.contentLength((Long) null);
            case "WRONG_LENGTH" -> first.contentLength(99L);
            case "WRONG_MIME" -> first.contentType("image/png");
            case "NO_ETAG" -> first.eTag(null);
            case "COPY_FAILURE" -> when(client.copyObject(any(CopyObjectRequest.class))).thenThrow(new IllegalStateException("synthetic upstream"));
            case "FINAL_NO_LENGTH" -> last.contentLength((Long) null);
            case "FINAL_WRONG_LENGTH" -> last.contentLength(99L);
            case "FINAL_WRONG_MIME" -> last.contentType("image/png");
            default -> throw new IllegalArgumentException(scenario);
        }
        when(client.headObject(any(HeadObjectRequest.class))).thenReturn(first.build(), last.build());
        assertThatThrownBy(() -> storage.verify(KEY, "application/pdf", 100)).isInstanceOf(BusinessException.class);
        if (List.of("NO_LENGTH", "WRONG_LENGTH", "WRONG_MIME", "NO_ETAG").contains(scenario)) {
            verify(client, never()).copyObject(any(CopyObjectRequest.class));
        }
    }

    @Test
    void currentObjectPaginationKeepsEachDeletionInsideTheRequestedEvidence() {
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class))).thenReturn(GetBucketVersioningResponse.builder().build());
        when(client.listObjectsV2(any(ListObjectsV2Request.class))).thenAnswer(call -> {
            var request = call.getArgument(0, ListObjectsV2Request.class);
            boolean first = request.continuationToken() == null;
            return ListObjectsV2Response.builder().isTruncated(first).nextContinuationToken(first ? "page-2" : null)
                    .contents(S3Object.builder().key(request.prefix() + (first ? "a.pdf" : "b.pdf")).build()).build();
        });
        assertThatCode(() -> storage.purgeEvidence(12L)).doesNotThrowAnyException();
        var deleted = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(client, times(4)).deleteObject(deleted.capture());
        assertThat(deleted.getAllValues()).allSatisfy(request -> {
            assertThat(request.key()).matches("evidence(-pending)?/12/[ab]\\.pdf");
            assertThat(request.bucket()).isEqualTo("private");
            assertThat(request.versionId()).isNull();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"FOREIGN_KEY", "STALLED_CURSOR", "TOO_MANY_OBJECTS"})
    void unsafeCurrentObjectListingsCannotClaimPurgeSuccess(String scenario) {
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class))).thenReturn(GetBucketVersioningResponse.builder().build());
        when(client.listObjectsV2(any(ListObjectsV2Request.class))).thenAnswer(call -> {
            var request = call.getArgument(0, ListObjectsV2Request.class);
            if (scenario.equals("FOREIGN_KEY")) {
                return ListObjectsV2Response.builder().contents(S3Object.builder().key("evidence/13/private.pdf").build()).build();
            }
            if (scenario.equals("TOO_MANY_OBJECTS")) {
                return ListObjectsV2Response.builder().contents(IntStream.range(0, 10001)
                        .mapToObj(i -> S3Object.builder().key(request.prefix() + i + ".pdf").build()).toList()).build();
            }
            return ListObjectsV2Response.builder().isTruncated(true).nextContinuationToken("same-page").build();
        });
        assertThatThrownBy(() -> storage.purgeEvidence(12L)).isInstanceOf(ServiceUnavailableException.class);
        var deleted = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        if (scenario.equals("TOO_MANY_OBJECTS")) {
            verify(client, times(10000)).deleteObject(deleted.capture());
            assertThat(deleted.getAllValues()).allSatisfy(request -> assertThat(request.key()).startsWith("evidence/12/"));
        } else {
            verify(client, never()).deleteObject(any(DeleteObjectRequest.class));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"NO_KEY", "FOREIGN_KEY", "NO_VERSION", "MARKER_NO_KEY", "MARKER_FOREIGN_KEY", "MARKER_NO_VERSION", "NO_NEXT_KEY", "STALLED_MARKERS", "TOO_MANY_VERSIONS", "TOO_MANY_MARKERS"})
    void incompleteVersionInventoryCannotEraseAnotherEvidenceOrReportCompletion(String scenario) {
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class))).thenReturn(
                GetBucketVersioningResponse.builder().status(BucketVersioningStatus.ENABLED).build());
        when(client.listObjectVersions(any(ListObjectVersionsRequest.class))).thenAnswer(call -> {
            var request = call.getArgument(0, ListObjectVersionsRequest.class);
            String own = request.prefix() + "proof.pdf";
            var response = ListObjectVersionsResponse.builder();
            if (scenario.equals("NO_NEXT_KEY")) {
                return response.isTruncated(true).build();
            }
            if (scenario.equals("STALLED_MARKERS")) {
                return response.isTruncated(true).nextKeyMarker("same-key").nextVersionIdMarker("same-version").build();
            }
            if (scenario.equals("TOO_MANY_VERSIONS")) {
                return response.versions(IntStream.range(0, 10001).mapToObj(i -> ObjectVersion.builder()
                        .key(own).versionId("v" + i).build()).toList()).build();
            }
            if (scenario.equals("TOO_MANY_MARKERS")) {
                return response.deleteMarkers(IntStream.range(0, 10001).mapToObj(i -> DeleteMarkerEntry.builder()
                        .key(own).versionId("v" + i).build()).toList()).build();
            }
            boolean marker = scenario.startsWith("MARKER_");
            String key = scenario.endsWith("NO_KEY") ? null : scenario.endsWith("FOREIGN_KEY") ? "evidence/13/other.pdf" : own;
            String version = scenario.endsWith("NO_VERSION") ? null : "v1";
            return marker ? response.deleteMarkers(DeleteMarkerEntry.builder().key(key).versionId(version).build()).build()
                    : response.versions(ObjectVersion.builder().key(key).versionId(version).build()).build();
        });
        assertThatThrownBy(() -> storage.purgeEvidence(12L)).isInstanceOf(ServiceUnavailableException.class);
        if (!scenario.startsWith("TOO_MANY_")) {
            verify(client, never()).deleteObject(any(DeleteObjectRequest.class));
        }
    }

    @Test
    void versionPaginationCarriesBothMarkersAndDeletesVersionsFromBothOwnedPrefixes() {
        when(client.getBucketVersioning(any(GetBucketVersioningRequest.class))).thenReturn(
                GetBucketVersioningResponse.builder().status(BucketVersioningStatus.ENABLED).build());
        when(client.listObjectVersions(any(ListObjectVersionsRequest.class))).thenAnswer(call -> {
            var request = call.getArgument(0, ListObjectVersionsRequest.class);
            boolean first = request.keyMarker() == null;
            if (!first) {
                assertThat(request.versionIdMarker()).isEqualTo("v1");
            }
            return ListObjectVersionsResponse.builder().isTruncated(first)
                    .nextKeyMarker(first ? "cursor" : null).nextVersionIdMarker(first ? "v1" : null)
                    .versions(ObjectVersion.builder().key(request.prefix() + "proof.pdf").versionId(first ? "v1" : "v2").build()).build();
        });
        assertThatCode(() -> storage.purgeEvidence(12L)).doesNotThrowAnyException();
        var removed = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(client, times(4)).deleteObject(removed.capture());
        assertThat(removed.getAllValues()).allSatisfy(request -> {
            assertThat(request.key()).matches("evidence(-pending)?/12/proof\\.pdf");
            assertThat(request.versionId()).isIn("v1", "v2");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"BUCKET", "ACCESS", "SECRET"})
    void incompletePrivateConfigurationCannotSignOrEraseAnything(String missing) {
        var unavailable = new PrivateEvidenceFileStorage(signer, client, missing.equals("BUCKET") ? "" : "private", "public",
                missing.equals("ACCESS") ? "" : "test", missing.equals("SECRET") ? "" : "test", true);
        assertThatThrownBy(() -> unavailable.download(KEY.replace("evidence-pending/", "evidence/")))
                .isInstanceOf(ServiceUnavailableException.class);
        verifyNoInteractions(client, signer);
    }

    @Test
    void signerFailureHasNoUsableCapabilityAndNoRawProviderMessage() {
        assertThatThrownBy(() -> storage.upload(KEY, "application/pdf", 100)).isInstanceOf(ServiceUnavailableException.class);
        assertThatThrownBy(() -> storage.download(KEY.replace("evidence-pending/", "evidence/")))
                .isInstanceOf(ServiceUnavailableException.class);
    }
}
