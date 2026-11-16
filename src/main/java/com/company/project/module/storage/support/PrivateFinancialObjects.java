package com.company.project.module.storage.support;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ServiceUnavailableException;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Private, bounded financial evidence. A sealed object never receives an upload capability. */
@Component
public class PrivateFinancialObjects {
    public static final int MAX_BYTES = 5242880;
    private final S3Client client;
    private final S3Presigner signer;
    private final String bucket;
    private final boolean configured;

    public PrivateFinancialObjects(
            S3Client client,
            S3Presigner signer,
            @Value("${app.storage.s3.private-bucket:}") String bucket,
            @Value("${app.storage.s3.bucket:}") String publicBucket,
            @Value("${app.storage.s3.access-key-id:}") String access,
            @Value("${app.storage.s3.secret-access-key:}") String secret,
            @Value("${app.storage.s3.private-bucket-confirmed:false}") boolean confirmed) {
        this.client = client;
        this.signer = signer;
        this.bucket = bucket;
        configured =
                confirmed
                        && !bucket.isBlank()
                        && !bucket.equals(publicBucket)
                        && !access.isBlank()
                        && !secret.isBlank();
    }

    public boolean available() {
        return configured;
    }

    public PrivateMediaFileResponse upload(String key, String mime, long size) {
        ready(key, "pending");
        validate(mime, size);
        try {
            var signed =
                    signer.presignPutObject(
                            PutObjectPresignRequest.builder()
                                    .signatureDuration(Duration.ofMinutes(5))
                                    .putObjectRequest(
                                            PutObjectRequest.builder()
                                                    .bucket(bucket)
                                                    .key(key)
                                                    .contentType(mime)
                                                    .contentLength(size)
                                                    .build())
                                    .build());
            Map<String, String> headers = new LinkedHashMap<>();
            signed.signedHeaders()
                    .forEach(
                            (name, values) -> {
                                if (!name.equalsIgnoreCase("host")) {
                                    headers.put(
                                            name.toLowerCase(Locale.ROOT),
                                            String.join(",", values));
                                }
                            });
            headers.put("content-type", mime);
            return new PrivateMediaFileResponse(
                    signed.url().toString(), "PUT", signed.expiration(), Map.copyOf(headers));
        } catch (RuntimeException failure) {
            throw unavailable();
        }
    }

    public String seal(String source, String target, String mime, long size) {
        ready(source, "pending");
        ready(target, "sealed");
        validate(mime, size);
        String[] sourceScope = source.split("/");
        String[] targetScope = target.split("/");
        if (!sourceScope[1].equals(targetScope[1]) || !sourceScope[3].equals(targetScope[3])) {
            throw new BadRequestException("Financial evidence scope differs");
        }
        try {
            HeadObjectResponse head =
                    client.headObject(
                            HeadObjectRequest.builder().bucket(bucket).key(source).build());
            if (!matches(head, mime, size) || head.eTag() == null || head.eTag().isBlank()) {
                throw mismatch();
            }
            try (var content =
                    client.getObject(
                            GetObjectRequest.builder()
                                    .bucket(bucket)
                                    .key(source)
                                    .ifMatch(head.eTag())
                                    .build())) {
                byte[] bytes = content.readNBytes(MAX_BYTES + 1);
                if (bytes.length != size || !signature(bytes, mime)) {
                    throw mismatch();
                }
            }
            client.copyObject(
                    CopyObjectRequest.builder()
                            .bucket(bucket)
                            .key(target)
                            .copySource(bucket + "/" + source)
                            .copySourceIfMatch(head.eTag())
                            .build());
            if (!matches(
                    client.headObject(
                            HeadObjectRequest.builder().bucket(bucket).key(target).build()),
                    mime,
                    size)) {
                throw mismatch();
            }
            return target;
        } catch (BusinessException failure) {
            throw failure;
        } catch (Exception failure) {
            throw unavailable();
        }
    }

    public PrivateMediaFileResponse download(String key) {
        ready(key, "sealed");
        try {
            var signed =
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
            return new PrivateMediaFileResponse(
                    signed.url().toString(), "GET", signed.expiration(), Map.of());
        } catch (RuntimeException failure) {
            throw unavailable();
        }
    }

    public static void validate(String mime, long size) {
        if (mime == null
                || !Set.of("image/jpeg", "image/png", "image/webp", "application/pdf")
                        .contains(mime)
                || size < 1
                || size > MAX_BYTES) {
            throw new BadRequestException("Invalid financial evidence file");
        }
    }

    private boolean matches(HeadObjectResponse head, String mime, long size) {
        return head.contentLength() != null
                && head.contentLength() == size
                && mime.equals(head.contentType());
    }

    private static boolean signature(byte[] bytes, String mime) {
        if (bytes.length < 8) {
            return false;
        }
        return switch (mime) {
            case "image/png" ->
                    bytes[0] == (byte) 137
                            && bytes[1] == 80
                            && bytes[2] == 78
                            && bytes[3] == 71
                            && bytes[4] == 13
                            && bytes[5] == 10
                            && bytes[6] == 26
                            && bytes[7] == 10;
            case "image/jpeg" ->
                    bytes[0] == (byte) 255 && bytes[1] == (byte) 216 && bytes[2] == (byte) 255;
            case "image/webp" ->
                    bytes.length >= 12
                            && bytes[0] == 82
                            && bytes[1] == 73
                            && bytes[2] == 70
                            && bytes[3] == 70
                            && bytes[8] == 87
                            && bytes[9] == 69
                            && bytes[10] == 66
                            && bytes[11] == 80;
            case "application/pdf" ->
                    bytes[0] == 37
                            && bytes[1] == 80
                            && bytes[2] == 68
                            && bytes[3] == 70
                            && bytes[4] == 45;
            default -> false;
        };
    }

    private void ready(String key, String state) {
        if (!configured) {
            throw unavailable();
        }
        if (key == null
                || !key.matches(
                        "private/(donation|event-finance)/"
                                + state
                                + "/[1-9][0-9]*/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            throw new BadRequestException("Invalid financial evidence object");
        }
    }

    private BusinessException mismatch() {
        return new BusinessException(
                "FINANCIAL_PROOF_MISMATCH", "Financial evidence differs", HttpStatus.CONFLICT);
    }

    private ServiceUnavailableException unavailable() {
        return new ServiceUnavailableException("Private financial evidence storage is unavailable");
    }
}
