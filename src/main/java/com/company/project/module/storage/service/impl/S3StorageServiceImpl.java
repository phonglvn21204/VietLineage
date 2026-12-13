package com.company.project.module.storage.service.impl;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.ServiceUnavailableException;
import com.company.project.module.restoration.support.RestorationAlbumFiles;
import com.company.project.module.storage.dto.request.PresignedUploadRequest;
import com.company.project.module.storage.dto.response.PresignedUploadResponse;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.storage.support.ImageUploadPolicy;
import com.company.project.module.storage.support.PrivateMediaObjects;
import com.company.project.module.storage.support.WebsiteMediaObjects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.net.URI;
import java.util.Map;
import java.util.UUID;

@Service
@Slf4j
class S3StorageServiceImpl implements StorageService {

    private static final Map<String, String> ALLOWED_IMAGE_MIME_TYPES = ImageUploadPolicy.MIME_TYPES;

    private static final DateTimeFormatter DATE_PATH_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM");

    private final S3Presigner s3Presigner;
    private final String bucket;
    private final String endpoint;
    private final String region;
    private final String publicBaseUrl;
    private final int durationMinutes;
    private final boolean configured;
    private final PrivateMediaObjects privateFiles;
    private final WebsiteMediaObjects websiteFiles;
    private final RestorationAlbumFiles restorationFiles;

    S3StorageServiceImpl(
            S3Presigner s3Presigner,
            String bucket,
            String endpoint,
            String region,
            String accessKeyId,
            String secretAccessKey,
            String publicBaseUrl,
            int durationMinutes,
            PrivateMediaObjects privateFiles) {
        this(s3Presigner, bucket, endpoint, region, accessKeyId, secretAccessKey, publicBaseUrl, durationMinutes,
                privateFiles, null);
    }

    S3StorageServiceImpl(
            S3Presigner s3Presigner, String bucket, String endpoint, String region,
            String accessKeyId, String secretAccessKey, String publicBaseUrl, int durationMinutes,
            PrivateMediaObjects privateFiles, WebsiteMediaObjects websiteFiles) {
        this(s3Presigner, bucket, endpoint, region, accessKeyId, secretAccessKey, publicBaseUrl,
                durationMinutes, privateFiles, websiteFiles, null);
    }

    @Autowired
    S3StorageServiceImpl(
            S3Presigner s3Presigner,
            @Value("${app.storage.s3.bucket:}") String bucket,
            @Value("${app.storage.s3.endpoint:}") String endpoint,
            @Value("${app.storage.s3.region:auto}") String region,
            @Value("${app.storage.s3.access-key-id:}") String accessKeyId,
            @Value("${app.storage.s3.secret-access-key:}") String secretAccessKey,
            @Value("${app.storage.s3.public-base-url:}") String publicBaseUrl,
            @Value("${app.storage.s3.presigned-duration-minutes:10}") int durationMinutes,
            PrivateMediaObjects privateFiles,
            WebsiteMediaObjects websiteFiles, RestorationAlbumFiles restorationFiles) {
        this.s3Presigner = s3Presigner;
        this.privateFiles = privateFiles;
        this.websiteFiles = websiteFiles;
        this.restorationFiles = restorationFiles;
        this.bucket = bucket;
        this.endpoint = endpoint;
        this.region = (region == null || region.isBlank()) ? "auto" : region;
        this.publicBaseUrl = publicBaseUrl;
        this.durationMinutes = durationMinutes > 0 ? durationMinutes : 10;
        this.configured = accessKeyId != null && !accessKeyId.isBlank()
                && secretAccessKey != null && !secretAccessKey.isBlank()
                && bucket != null && !bucket.isBlank();
    }

    @Override
    public PresignedUploadResponse generatePresignedUploadUrl(Long userId, PresignedUploadRequest request) {
        if (userId == null) {
            throw new BadRequestException("User ID is required");
        }
        if (!configured) {
            log.warn("Storage credentials or bucket not configured. Denying presigned URL request.");
            throw new ServiceUnavailableException("Storage service is not configured");
        }

        String normalizedMime = request.getContentType() == null ? "" : request.getContentType().trim().toLowerCase();
        String safeExtension = ALLOWED_IMAGE_MIME_TYPES.get(normalizedMime);
        if (safeExtension == null) {
            throw new BadRequestException("Unsupported image type: " + request.getContentType()
                    + ". Allowed types: image/jpeg, image/png, image/webp, image/gif");
        }

        long maxSizeBytes = request.getTargetType().getMaxSizeBytes();
        if (request.getFileSize() != null && request.getFileSize() > maxSizeBytes) {
            throw new BadRequestException("File size (" + request.getFileSize() + " bytes) exceeds maximum allowed for "
                    + request.getTargetType().name() + " (" + maxSizeBytes + " bytes)");
        }

        String datePath = LocalDate.now().format(DATE_PATH_FORMATTER);
        String objectKey = String.format("%s/%d/%s/%s%s",
                request.getTargetType().getFolderPrefix(),
                userId,
                datePath,
                UUID.randomUUID(),
                safeExtension);

        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(bucket)
                .key(objectKey)
                .contentType(normalizedMime)
                .build();

        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                .signatureDuration(Duration.ofMinutes(durationMinutes))
                .putObjectRequest(putObjectRequest)
                .build();

        PresignedPutObjectRequest presignedPutObjectRequest = s3Presigner.presignPutObject(presignRequest);
        String uploadUrl = presignedPutObjectRequest.url().toString();
        Instant expiresAt = presignedPutObjectRequest.expiration();

        String finalPublicUrl = buildPublicUrl(objectKey);

        log.info("Generated presigned upload URL for user={} targetType={} key={}",
                userId, request.getTargetType(), objectKey);

        return PresignedUploadResponse.builder()
                .uploadUrl(uploadUrl)
                .publicUrl(finalPublicUrl)
                .objectKey(objectKey)
                .httpMethod("PUT")
                .expiresAt(expiresAt)
                .requiredHeaders(Map.of("Content-Type", normalizedMime))
                .build();
    }

    @Override
    public PrivateMediaFileResponse privateMediaUpload(String key, String contentType, long size) {
        return privateFiles.upload(key, contentType, size);
    }

    @Override
    public String sealPrivateMedia(String sourceKey, String sealedKey, String contentType, long size) {
        return privateFiles.seal(sourceKey, sealedKey, contentType, size);
    }

    @Override
    public PrivateMediaFileResponse privateMediaDownload(String key) {
        return privateFiles.download(key);
    }

    @Override
    public PrivateMediaFileResponse mediaAssetDownload(String storedUrl, Long uploaderId) {
        if (storedUrl != null && storedUrl.startsWith("restoration-result:")) {
            return restorationFiles == null ? null : restorationFiles.download(storedUrl, uploaderId);
        }
        String key = mediaObjectKey(storedUrl, uploaderId);
        if (key == null) return null;
        if (!configured) {
            throw new ServiceUnavailableException("Storage service is not configured");
        }
        try {
            var signed = s3Presigner.presignGetObject(GetObjectPresignRequest.builder()
                    .signatureDuration(Duration.ofMinutes(Math.min(durationMinutes, 5)))
                    .getObjectRequest(GetObjectRequest.builder().bucket(bucket).key(key).build())
                    .build());
            return new PrivateMediaFileResponse(signed.url().toString(), "GET", signed.expiration(), Map.of());
        } catch (RuntimeException failure) {
            throw new ServiceUnavailableException("Media storage is unavailable");
        }
    }

    @Override
    public PrivateMediaFileResponse websiteMediaUpload(String key, String contentType, long size) {
        if (websiteFiles == null) {
            throw new ServiceUnavailableException("Website media storage is unavailable");
        }
        return websiteFiles.upload(key, contentType, size);
    }

    @Override
    public String sealWebsiteMedia(String sourceKey, String sealedKey, String contentType, long size) {
        if (websiteFiles == null) {
            throw new ServiceUnavailableException("Website media storage is unavailable");
        }
        return websiteFiles.seal(sourceKey, sealedKey, contentType, size);
    }

    @Override
    public PrivateMediaFileResponse websiteMediaDownload(String key, String contentType, boolean inline) {
        if (websiteFiles == null) {
            throw new ServiceUnavailableException("Website media storage is unavailable");
        }
        return websiteFiles.download(key, contentType, inline);
    }

    /** Only URLs issued for this bucket and this uploader can be converted to object keys. */
    private String mediaObjectKey(String storedUrl, Long uploaderId) {
        if (storedUrl == null || uploaderId == null || uploaderId <= 0) return null;
        String key = null;
        String[] bases = {publicBaseUrl, endpoint == null || endpoint.isBlank() ? null
                : endpoint.replaceAll("/+$", "") + "/" + bucket};
        for (String candidate : bases) {
            if (candidate == null || candidate.isBlank()) continue;
            String base = candidate.replaceAll("/+$", "");
            if (storedUrl.startsWith(base + "/")) {
                key = storedUrl.substring(base.length() + 1);
                break;
            }
        }
        if (key == null || !key.matches("media/" + uploaderId
                + "/[0-9]{4}-[0-9]{2}/[0-9a-f-]{36}\\.(jpg|png|webp|gif)")) return null;
        try {
            URI uri = URI.create(storedUrl);
            if (!("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))
                    || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) return null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
        return key;
    }

    private String buildPublicUrl(String objectKey) {
        if (publicBaseUrl != null && !publicBaseUrl.isBlank()) {
            String base = publicBaseUrl.endsWith("/") ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1) : publicBaseUrl;
            return base + "/" + objectKey;
        }
        if (endpoint != null && !endpoint.isBlank()) {
            String base = endpoint.endsWith("/") ? endpoint.substring(0, endpoint.length() - 1) : endpoint;
            return base + "/" + bucket + "/" + objectKey;
        }
        return String.format("https://%s.s3.%s.amazonaws.com/%s", bucket, region, objectKey);
    }
}

