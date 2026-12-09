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
import java.util.Map;
import java.util.Locale;

/** Uses the existing S3 clients/configuration; never falls back to the public bucket. */
@Component
public class PrivateMediaObjects {
    private final S3Presigner signer;
    private final S3Client client;
    private final String bucket;
    private final boolean configured;

    public PrivateMediaObjects(S3Presigner signer, S3Client client,
            @Value("${app.storage.s3.private-bucket:}") String bucket,
            @Value("${app.storage.s3.bucket:}") String publicBucket,
            @Value("${app.storage.s3.access-key-id:}") String access,
            @Value("${app.storage.s3.secret-access-key:}") String secret,
            @Value("${app.storage.s3.private-bucket-confirmed:false}") boolean confirmed) {
        this.signer = signer;
        this.client = client;
        this.bucket = bucket;
        this.configured = confirmed && !bucket.isBlank() && !bucket.equals(publicBucket)
                && !access.isBlank() && !secret.isBlank();
    }

    public PrivateMediaFileResponse upload(String key, String mime, long size) {
        return upload(key, mime, size, false);
    }

    public PrivateMediaFileResponse uploadSuccession(String key, String mime, long size) {
        return upload(key, mime, size, true);
    }

    private PrivateMediaFileResponse upload(String key, String mime, long size, boolean proof) {
        ready(key, true, proof);
        policy(mime, size, proof);
        try {
            var signed = signer.presignPutObject(PutObjectPresignRequest.builder()
                    .signatureDuration(Duration.ofMinutes(5))
                    .putObjectRequest(PutObjectRequest.builder().bucket(bucket).key(key)
                            .contentType(mime).contentLength(size).build()).build());
            Map<String, String> headers = new LinkedHashMap<>();
            signed.signedHeaders().forEach((name, values) -> {
                if (!name.equalsIgnoreCase("host")) {
                    headers.put(name.toLowerCase(Locale.ROOT), String.join(",", values));
                }
            });
            headers.put("content-type", mime);
            return new PrivateMediaFileResponse(signed.url().toString(), "PUT", signed.expiration(), Map.copyOf(headers));
        } catch (RuntimeException failure) {
            throw unavailable();
        }
    }

    public String seal(String source, String target, String mime, long size) {
        return seal(source, target, mime, size, false);
    }

    public String sealSuccession(String source, String target, String mime, long size) {
        return seal(source, target, mime, size, true);
    }

    private String seal(String source, String target, String mime, long size, boolean proof) {
        ready(source, true, proof);
        ready(target, false, proof);
        policy(mime, size, proof);
        if (!source.split("/")[1].equals(target.split("/")[1])) {
            throw new BadRequestException("Invalid media object scope");
        }
        try {
            HeadObjectResponse head = client.headObject(HeadObjectRequest.builder().bucket(bucket).key(source).build());
            if (!matches(head, mime, size)) {
                throw new BusinessException("MEDIA_FILE_MISMATCH", "Uploaded file metadata differs", HttpStatus.CONFLICT);
            }
            if (head.eTag() == null || head.eTag().isBlank()) {
                throw unavailable();
            }
            // A still-live PUT may replace the pending object. The conditional copy seals one observed revision.
            client.copyObject(CopyObjectRequest.builder().bucket(bucket).key(target)
                    .copySource(bucket + "/" + source).copySourceIfMatch(head.eTag()).build());
            if (!matches(client.headObject(HeadObjectRequest.builder().bucket(bucket).key(target).build()), mime, size)) {
                throw unavailable();
            }
            return target;
        } catch (BusinessException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw unavailable();
        }
    }

    public PrivateMediaFileResponse download(String key) {
        return download(key, false);
    }

    public PrivateMediaFileResponse downloadSuccession(String key) {
        return download(key, true);
    }

    private PrivateMediaFileResponse download(String key, boolean proof) {
        ready(key, false, proof);
        try {
            var signed = signer.presignGetObject(GetObjectPresignRequest.builder()
                    .signatureDuration(Duration.ofSeconds(60))
                    .getObjectRequest(GetObjectRequest.builder().bucket(bucket).key(key)
                            .responseContentDisposition("attachment").build()).build());
            return new PrivateMediaFileResponse(signed.url().toString(), "GET", signed.expiration(), Map.of());
        } catch (RuntimeException failure) {
            throw unavailable();
        }
    }

    private boolean matches(HeadObjectResponse head, String mime, long size) {
        return head.contentLength() != null && head.contentLength() == size && mime.equals(head.contentType());
    }

    private void ready(String key, boolean pending, boolean proof) {
        if (!configured) {
            throw unavailable();
        }
        String prefix = proof ? (pending ? "succession-pending/" : "succession-evidence/")
                : (pending ? "event-media-pending/" : "event-media/");
        String extensions = proof ? "(jpg|png|pdf)" : "(jpg|png|webp|gif)";
        if (key == null || !key.matches(prefix + "[1-9][0-9]*/[0-9a-f]{8}-[0-9a-f]{4}-"
                + "[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\." + extensions)) {
            throw new BadRequestException("Invalid private media object key");
        }
    }

    private void policy(String mime, long size, boolean proof) {
        if (proof) {
            SuccessionProofPolicy.extension(mime);
            SuccessionProofPolicy.size(size);
        } else {
            ImageUploadPolicy.extension(mime);
            ImageUploadPolicy.size(size);
        }
    }

    private ServiceUnavailableException unavailable() {
        return new ServiceUnavailableException("Private media storage is unavailable");
    }
}
