package com.company.project.module.storage.config;

import java.net.URI;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Configuration
@Slf4j
public class StorageConfig {

    @Bean
    public S3Presigner s3Presigner(
            @Value("${app.storage.s3.endpoint:}") String endpoint,
            @Value("${app.storage.s3.region:auto}") String region,
            @Value("${app.storage.s3.access-key-id:}") String accessKeyId,
            @Value("${app.storage.s3.secret-access-key:}") String secretAccessKey) {

        String safeKey = (accessKeyId == null || accessKeyId.isBlank()) ? "unconfigured-key" : accessKeyId;
        String safeSecret = (secretAccessKey == null || secretAccessKey.isBlank()) ? "unconfigured-secret" : secretAccessKey;
        String safeRegion = (region == null || region.isBlank()) ? "auto" : region;

        S3Presigner.Builder builder = S3Presigner.builder()
                .region(Region.of(safeRegion))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(safeKey, safeSecret)
                ));

        if (endpoint != null && !endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint));
        }

        return builder.build();
    }
}

