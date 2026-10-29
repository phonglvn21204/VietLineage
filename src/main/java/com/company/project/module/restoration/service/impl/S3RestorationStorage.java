package com.company.project.module.restoration.service.impl;

import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.restoration.service.RestorationStorage;
import com.company.project.module.restoration.validator.RestorationInput;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

@Service
public class S3RestorationStorage implements RestorationStorage {
    private final S3Client client;
    private final S3Presigner signer;
    private final String bucket;
    private final boolean configured;

    public S3RestorationStorage(S3Client client, S3Presigner signer,
            @Value("${app.storage.s3.private-bucket:}") String bucket,
            @Value("${app.storage.s3.bucket:}") String publicBucket,
            @Value("${app.storage.s3.access-key-id:}") String access,
            @Value("${app.storage.s3.secret-access-key:}") String secret,
            @Value("${app.storage.s3.private-bucket-confirmed:false}") boolean confirmed) {
        this.client = client;
        this.signer = signer;
        this.bucket = bucket;
        this.configured = confirmed && !bucket.isBlank() && !bucket.equals(publicBucket)
                && !access.isBlank() && !secret.isBlank();
    }

    @Override
    public void requireReady() {
        if (!configured) {
            throw RestorationException.unavailable();
        }
    }

    @Override
    public PrivateMediaFileResponse upload(String key, String mime, long size) {
        key(key, true);
        try {
            var signed = signer.presignPutObject(PutObjectPresignRequest.builder().signatureDuration(Duration.ofMinutes(5))
                    .putObjectRequest(PutObjectRequest.builder().bucket(bucket).key(key)
                            .contentType(mime).contentLength(size).build()).build());
            Map<String, String> headers = new LinkedHashMap<>();
            signed.signedHeaders().forEach((name, values) -> {
                if (!"host".equalsIgnoreCase(name)) {
                    headers.put(name, String.join(",", values));
                }
            });
            return new PrivateMediaFileResponse(signed.url().toString(), "PUT", signed.expiration(), Map.copyOf(headers));
        } catch (RuntimeException ex) {
            throw RestorationException.unavailable();
        }
    }

    @Override
    public byte[] readUpload(String key, String mime, long size) {
        key(key, true);
        try {
            var head = client.headObject(HeadObjectRequest.builder().bucket(bucket).key(key).build());
            if (head.contentLength() == null || head.contentLength() != size || !mime.equals(head.contentType())
                    || head.eTag() == null) {
                throw RestorationException.invalid();
            }
            return bytes(GetObjectRequest.builder().bucket(bucket).key(key).ifMatch(head.eTag()).build(),
                    RestorationInput.INPUT_BYTES, size);
        } catch (S3Exception ex) {
            throw RestorationException.unavailable();
        }
    }

    @Override
    public void write(String key, byte[] bytes, String mime) {
        key(key, false);
        if (bytes.length == 0 || bytes.length > RestorationInput.OUTPUT_BYTES) {
            throw RestorationException.invalid();
        }
        try {
            // Immutable keys allow recovery after a lost DB acknowledgement without replacing an earlier result.
            client.putObject(PutObjectRequest.builder().bucket(bucket).key(key).contentType(mime)
                    .overrideConfiguration(c -> c.putHeader("If-None-Match", "*")).build(), RequestBody.fromBytes(bytes));
        } catch (S3Exception ex) {
            if (ex.statusCode() != 412 || !read(key).map(existing -> Arrays.equals(existing, bytes)).orElse(false)) {
                throw RestorationException.unavailable();
            }
        }
    }

    @Override
    public Optional<byte[]> read(String key) {
        key(key, false);
        try {
            return Optional.of(bytes(GetObjectRequest.builder().bucket(bucket).key(key).build(),
                    RestorationInput.OUTPUT_BYTES, -1));
        } catch (S3Exception ex) {
            if (ex.statusCode() == 404) {
                return Optional.empty();
            }
            throw RestorationException.unavailable();
        }
    }

    @Override
    public PrivateMediaFileResponse download(String key) {
        key(key, false);
        try {
            var signed = signer.presignGetObject(GetObjectPresignRequest.builder().signatureDuration(Duration.ofSeconds(60))
                    .getObjectRequest(GetObjectRequest.builder().bucket(bucket).key(key)
                            .responseContentDisposition("attachment").build()).build());
            return new PrivateMediaFileResponse(signed.url().toString(), "GET", signed.expiration(), Map.of());
        } catch (RuntimeException ex) {
            throw RestorationException.unavailable();
        }
    }

    private byte[] bytes(GetObjectRequest request, int max, long exact) {
        try (var response = client.getObject(request)) {
            Long size = response.response().contentLength();
            if (size == null || size <= 0 || size > max || exact >= 0 && size != exact) {
                response.abort();
                throw RestorationException.invalid();
            }
            byte[] result = response.readNBytes(max + 1);
            if (result.length != size || result.length > max) {
                response.abort();
                throw RestorationException.invalid();
            }
            return result;
        } catch (IOException ex) {
            throw RestorationException.unavailable();
        }
    }

    private void key(String key, boolean pending) {
        requireReady();
        String kind = pending ? "pending" : "(original|source|result)";
        if (key == null || !key.matches("restoration/" + kind + "/[1-9][0-9]*/[0-9a-f-]{36}")) {
            throw RestorationException.invalid();
        }
    }
}
