package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.ServiceUnavailableException;
import com.company.project.module.familytree.dto.response.EvidenceFileResponse;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.service.EvidenceFileStorage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketVersioningStatus;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetBucketVersioningRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
class PrivateEvidenceFileStorage implements EvidenceFileStorage {
    private final S3Presigner signer;
    private final S3Client client;
    private final String bucket;
    private final boolean configured;

    PrivateEvidenceFileStorage(
            S3Presigner signer,
            S3Client client,
            @Value("${app.storage.s3.private-bucket:}") String bucket,
            @Value("${app.storage.s3.bucket:}") String publicBucket,
            @Value("${app.storage.s3.access-key-id:}") String access,
            @Value("${app.storage.s3.secret-access-key:}") String secret,
            @Value("${app.storage.s3.private-bucket-confirmed:false}") boolean privateConfirmed) {
        this.signer = signer;
        this.client = client;
        this.bucket = bucket;
        configured =
                privateConfirmed
                        && !bucket.isBlank()
                        && !bucket.equals(publicBucket)
                        && !access.isBlank()
                        && !secret.isBlank();
    }

    private void ready(String key) {
        if (!configured) {
            throw new ServiceUnavailableException("Private evidence storage is not configured");
        }
        if (key == null
                || !key.matches("evidence(-pending)?/[0-9]+/[0-9a-f-]{36}\\.(pdf|jpg|png|webp)")) {
            throw new BadRequestException("Invalid private object key");
        }
    }

    @Override
    public EvidenceFileResponse upload(String key, String contentType, long size) {
        ready(key);
        if (!key.startsWith("evidence-pending/")) {
            throw new BadRequestException("Only pending keys can receive an upload");
        }
        try {
            var put =
                    signer.presignPutObject(
                            PutObjectPresignRequest.builder()
                                    .signatureDuration(Duration.ofMinutes(5))
                                    .putObjectRequest(
                                            PutObjectRequest.builder()
                                                    .bucket(bucket)
                                                    .key(key)
                                                    .contentType(contentType)
                                                    .contentLength(size)
                                                    .build())
                                    .build());
            Map<String, String> headers = new LinkedHashMap<>();
            put.signedHeaders()
                    .forEach(
                            (name, values) -> {
                                if (!name.equalsIgnoreCase("host")) {
                                    headers.put(name, String.join(",", values));
                                }
                            });
            headers.put("Content-Type", contentType);
            return new EvidenceFileResponse(
                    put.url().toString(), "PUT", put.expiration(), headers, null);
        } catch (RuntimeException ex) {
            throw new ServiceUnavailableException("Private evidence upload is unavailable");
        }
    }

    @Override
    public String verify(String key, String contentType, long size) {
        ready(key);
        HeadObjectResponse object;
        try {
            object = client.headObject(HeadObjectRequest.builder().bucket(bucket).key(key).build());
        } catch (RuntimeException ex) {
            throw new ServiceUnavailableException("Private evidence verification is unavailable");
        }
        if (object.contentLength() == null
                || object.contentLength() != size
                || !contentType.equals(object.contentType())) {
            throw new GenealogyException(
                    "EVIDENCE_FILE_MISMATCH",
                    "Uploaded file metadata differs",
                    HttpStatus.CONFLICT);
        }
        // The PUT URL can remain usable for five minutes. Seal a conditional copy at a key never
        // signed for PUT.
        String sealed =
                key.substring(0, key.lastIndexOf('/') + 1).replace("evidence-pending/", "evidence/")
                        + UUID.randomUUID()
                        + key.substring(key.lastIndexOf('.'));
        try {
            if (object.eTag() == null) {
                throw new IllegalStateException();
            }
            client.copyObject(
                    CopyObjectRequest.builder()
                            .bucket(bucket)
                            .key(sealed)
                            .copySource(bucket + "/" + key)
                            .copySourceIfMatch(object.eTag())
                            .build());
            var finalObject =
                    client.headObject(
                            HeadObjectRequest.builder().bucket(bucket).key(sealed).build());
            if (finalObject.contentLength() == null
                    || finalObject.contentLength() != size
                    || !contentType.equals(finalObject.contentType())) {
                throw new IllegalStateException();
            }
            return sealed;
        } catch (RuntimeException ex) {
            throw new ServiceUnavailableException("Private evidence sealing is unavailable");
        }
    }

    @Override
    public EvidenceFileResponse download(String key) {
        ready(key);
        if (!key.startsWith("evidence/")) {
            throw new BadRequestException("Pending files cannot be downloaded");
        }
        try {
            var get =
                    signer.presignGetObject(
                            GetObjectPresignRequest.builder()
                                    .signatureDuration(Duration.ofSeconds(60))
                                    .getObjectRequest(
                                            GetObjectRequest.builder()
                                                    .bucket(bucket)
                                                    .key(key)
                                                    .responseContentDisposition("attachment")
                                                    .build())
                                    .build());
            return new EvidenceFileResponse(
                    get.url().toString(), "GET", get.expiration(), Map.of(), null);
        } catch (RuntimeException ex) {
            throw new ServiceUnavailableException("Private evidence download is unavailable");
        }
    }

    @Override
    public void purgeEvidence(Long id) {
        if (id == null || id < 1) {
            throw new BadRequestException("Invalid evidence ID");
        }
        ready("evidence/" + id + "/" + UUID.randomUUID() + ".pdf");
        try {
            var versioning =
                    client.getBucketVersioning(
                            GetBucketVersioningRequest.builder().bucket(bucket).build());
            if (versioning.status() == BucketVersioningStatus.UNKNOWN_TO_SDK_VERSION) {
                throw new IllegalStateException();
            }
            boolean versions =
                    versioning.status() == BucketVersioningStatus.ENABLED
                            || versioning.status() == BucketVersioningStatus.SUSPENDED;
            for (String prefix : List.of("evidence/" + id + "/", "evidence-pending/" + id + "/")) {
                if (versions) {
                    purgeVersions(prefix);
                } else {
                    purgeCurrent(prefix);
                }
            }
        } catch (RuntimeException ex) {
            throw new ServiceUnavailableException(
                    "Private evidence deletion is unavailable; retry the request");
        }
    }

    private void purgeCurrent(String prefix) {
        String cursor = null;
        int count = 0;
        do {
            var page =
                    client.listObjectsV2(
                            ListObjectsV2Request.builder()
                                    .bucket(bucket)
                                    .prefix(prefix)
                                    .continuationToken(cursor)
                                    .maxKeys(1000)
                                    .build());
            for (var object : page.contents()) {
                if (++count > 10_000 || !object.key().startsWith(prefix)) {
                    throw new IllegalStateException();
                }
                client.deleteObject(
                        DeleteObjectRequest.builder().bucket(bucket).key(object.key()).build());
            }
            String next =
                    Boolean.TRUE.equals(page.isTruncated()) ? page.nextContinuationToken() : null;
            if (Boolean.TRUE.equals(page.isTruncated()) && (next == null || next.equals(cursor))) {
                throw new IllegalStateException();
            }
            cursor = next;
        } while (cursor != null);
    }

    private void purgeVersions(String prefix) {
        String keyMarker = null, versionMarker = null;
        int count = 0;
        do {
            var page =
                    client.listObjectVersions(
                            ListObjectVersionsRequest.builder()
                                    .bucket(bucket)
                                    .prefix(prefix)
                                    .keyMarker(keyMarker)
                                    .versionIdMarker(versionMarker)
                                    .maxKeys(1000)
                                    .build());
            for (var object : page.versions()) {
                if (++count > 10_000) {
                    throw new IllegalStateException();
                }
                deleteVersion(prefix, object.key(), object.versionId());
            }
            for (var marker : page.deleteMarkers()) {
                if (++count > 10_000) {
                    throw new IllegalStateException();
                }
                deleteVersion(prefix, marker.key(), marker.versionId());
            }
            String nextKey = Boolean.TRUE.equals(page.isTruncated()) ? page.nextKeyMarker() : null;
            String nextVersion =
                    Boolean.TRUE.equals(page.isTruncated()) ? page.nextVersionIdMarker() : null;
            if (Boolean.TRUE.equals(page.isTruncated())
                    && (nextKey == null
                            || Objects.equals(nextKey, keyMarker)
                                    && Objects.equals(nextVersion, versionMarker))) {
                throw new IllegalStateException();
            }
            keyMarker = nextKey;
            versionMarker = nextVersion;
        } while (keyMarker != null);
    }

    private void deleteVersion(String prefix, String key, String version) {
        if (key == null || !key.startsWith(prefix) || version == null) {
            throw new IllegalStateException();
        }
        client.deleteObject(
                DeleteObjectRequest.builder().bucket(bucket).key(key).versionId(version).build());
    }
}
