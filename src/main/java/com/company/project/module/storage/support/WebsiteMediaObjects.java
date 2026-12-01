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

/** Private, size- and signature-checked media objects for clan website posts. */
@Component
public class WebsiteMediaObjects {
    private final S3Presigner signer;
    private final S3Client client;
    private final String bucket;
    private final boolean configured;

    public WebsiteMediaObjects(
            S3Presigner signer,
            S3Client client,
            @Value("${app.storage.s3.private-bucket:}") String bucket,
            @Value("${app.storage.s3.bucket:}") String publicBucket,
            @Value("${app.storage.s3.access-key-id:}") String access,
            @Value("${app.storage.s3.secret-access-key:}") String secret,
            @Value("${app.storage.s3.private-bucket-confirmed:false}") boolean confirmed) {
        this.signer = signer;
        this.client = client;
        this.bucket = bucket;
        this.configured = confirmed
                && !bucket.isBlank()
                && !bucket.equals(publicBucket)
                && !access.isBlank()
                && !secret.isBlank();
    }

    public PrivateMediaFileResponse upload(String key, String mime, long size) {
        ready(key, true);
        WebsiteMediaPolicy.validate(mime, size);
        try {
            var signed = signer.presignPutObject(PutObjectPresignRequest.builder()
                    .signatureDuration(Duration.ofMinutes(5))
                    .putObjectRequest(PutObjectRequest.builder()
                            .bucket(bucket)
                            .key(key)
                            .contentType(mime)
                            .contentLength(size)
                            .build())
                    .build());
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
        ready(source, true);
        ready(target, false);
        WebsiteMediaPolicy.validate(mime, size);
        if (!source.split("/")[1].equals(target.split("/")[1])) {
            throw new BadRequestException("Invalid website media object scope");
        }
        try {
            HeadObjectResponse head = client.headObject(HeadObjectRequest.builder().bucket(bucket).key(source).build());
            if (!matches(head, mime, size) || head.eTag() == null || head.eTag().isBlank()) {
                throw mismatch();
            }
            try (var content = client.getObject(GetObjectRequest.builder()
                    .bucket(bucket)
                    .key(source)
                    .ifMatch(head.eTag())
                    .range("bytes=0-" + (WebsiteMediaPolicy.SIGNATURE_READ_BYTES - 1))
                    .build())) {
                byte[] headerBytes = content.readNBytes(WebsiteMediaPolicy.SIGNATURE_READ_BYTES);
                if (!WebsiteMediaPolicy.signature(headerBytes, mime)) {
                    throw mismatch();
                }
            }
            client.copyObject(CopyObjectRequest.builder()
                    .bucket(bucket)
                    .key(target)
                    .copySource(bucket + "/" + source)
                    .copySourceIfMatch(head.eTag())
                    .build());
            HeadObjectResponse sealedHead = client.headObject(
                    HeadObjectRequest.builder().bucket(bucket).key(target).build());
            if (!matches(sealedHead, mime, size)) {
                throw mismatch();
            }
            return target;
        } catch (BusinessException failure) {
            throw failure;
        } catch (Exception failure) {
            throw unavailable();
        }
    }

    public PrivateMediaFileResponse download(String key, String mime, boolean inline) {
        ready(key, false);
        WebsiteMediaPolicy.extension(mime);
        try {
            var signed = signer.presignGetObject(GetObjectPresignRequest.builder()
                    .signatureDuration(Duration.ofSeconds(60))
                    .getObjectRequest(GetObjectRequest.builder()
                            .bucket(bucket)
                            .key(key)
                            .responseContentType(mime)
                            .responseContentDisposition(inline ? "inline" : "attachment")
                            .build())
                    .build());
            return new PrivateMediaFileResponse(signed.url().toString(), "GET", signed.expiration(), Map.of());
        } catch (RuntimeException failure) {
            throw unavailable();
        }
    }

    private boolean matches(HeadObjectResponse head, String mime, long size) {
        return head.contentLength() != null
                && head.contentLength() == size
                && mime.equals(head.contentType());
    }

    private void ready(String key, boolean pending) {
        if (!configured) {
            throw unavailable();
        }
        String prefix = pending ? "website-media-pending/" : "website-media/";
        if (key == null || !key.matches(prefix + "[1-9][0-9]*/[0-9a-f]{8}-[0-9a-f]{4}-"
                + "[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png|webp|mp4|webm|pdf)")) {
            throw new BadRequestException("Invalid website media object key");
        }
    }

    private BusinessException mismatch() {
        return new BusinessException("WEBSITE_MEDIA_FILE_MISMATCH", "Uploaded website media differs", HttpStatus.CONFLICT);
    }

    private ServiceUnavailableException unavailable() {
        return new ServiceUnavailableException("Website media storage is unavailable");
    }
}
