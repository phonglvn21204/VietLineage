package com.company.project.module.storage.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;
import java.time.Duration;

@Configuration
public class StorageConfig {

    @Bean
    public S3Client evidenceS3Client(
            @Value("${app.storage.s3.endpoint:}") String endpoint,
            @Value("${app.storage.s3.region:auto}") String region,
            @Value("${app.storage.s3.access-key-id:}") String access,
            @Value("${app.storage.s3.secret-access-key:}") String secret,
            @Value("${app.storage.s3.path-style-access-enabled:false}") boolean pathStyle) {
        var builder =
                S3Client.builder()
                        .region(Region.of(region.isBlank() ? "auto" : region))
                        .credentialsProvider(
                                StaticCredentialsProvider.create(
                                        AwsBasicCredentials.create(
                                                access.isBlank() ? "unconfigured-key" : access,
                                                secret.isBlank() ? "unconfigured-secret" : secret)))
                        .serviceConfiguration(
                                S3Configuration.builder().pathStyleAccessEnabled(pathStyle).build())
                        .overrideConfiguration(
                                c ->
                                        c.apiCallTimeout(Duration.ofSeconds(10))
                                                .apiCallAttemptTimeout(Duration.ofSeconds(5)));
        if (!endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint));
        }
        return builder.build();
    }

    @Bean
    public S3Presigner s3Presigner(
            @Value("${app.storage.s3.endpoint:}") String endpoint,
            @Value("${app.storage.s3.presigner-endpoint:}") String presignerEndpoint,
            @Value("${app.storage.s3.region:auto}") String region,
            @Value("${app.storage.s3.access-key-id:}") String accessKeyId,
            @Value("${app.storage.s3.secret-access-key:}") String secretAccessKey,
            @Value("${app.storage.s3.path-style-access-enabled:false}") boolean pathStyle) {

        String safeKey =
                (accessKeyId == null || accessKeyId.isBlank()) ? "unconfigured-key" : accessKeyId;
        String safeSecret =
                (secretAccessKey == null || secretAccessKey.isBlank())
                        ? "unconfigured-secret"
                        : secretAccessKey;
        String safeRegion = (region == null || region.isBlank()) ? "auto" : region;

        S3Presigner.Builder builder =
                S3Presigner.builder()
                        .region(Region.of(safeRegion))
                        .serviceConfiguration(
                                S3Configuration.builder()
                                        .pathStyleAccessEnabled(pathStyle)
                                        .checksumValidationEnabled(false)
                                        .build())
                        .credentialsProvider(
                                StaticCredentialsProvider.create(
                                        AwsBasicCredentials.create(safeKey, safeSecret)));

        // Sign browser URLs for the external host while SDK requests use the Docker hostname.
        String signingEndpoint = presignerEndpoint.isBlank() ? endpoint : presignerEndpoint;
        if (signingEndpoint != null && !signingEndpoint.isBlank()) {
            builder.endpointOverride(URI.create(signingEndpoint));
        }

        return builder.build();
    }
}
