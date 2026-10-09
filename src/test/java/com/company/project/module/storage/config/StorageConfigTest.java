package com.company.project.module.storage.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.time.Duration;

class StorageConfigTest {
    private final StorageConfig config = new StorageConfig();

    @Test
    void minioBrowserUploadUsesExternalEndpointAndPathStyle() {
        try (var signer =
                config.s3Presigner(
                        "http://minio:9000",
                        "http://localhost:19000",
                        "us-east-1",
                        "test-key",
                        "test-secret",
                        true)) {
            var request = signer.presignPutObject(upload());
            assertThat(request.url().getHost()).isEqualTo("localhost");
            assertThat(request.url().getPort()).isEqualTo(19000);
            assertThat(request.url().getPath()).isEqualTo("/demo-bucket/avatar.png");
            assertThat(request.signedHeaders()).containsOnlyKeys("host", "content-type");
        }
    }

    @Test
    void existingEndpointRemainsTheFallbackWhenExternalEndpointIsOmitted() {
        try (var signer =
                config.s3Presigner(
                        "https://s3.example.test",
                        "",
                        "us-east-1",
                        "test-key",
                        "test-secret",
                        false)) {
            var request = signer.presignPutObject(upload());
            assertThat(request.url().getHost()).isEqualTo("demo-bucket.s3.example.test");
            assertThat(request.url().getPath()).isEqualTo("/avatar.png");
        }
    }

    private PutObjectPresignRequest upload() {
        return PutObjectPresignRequest.builder()
                .signatureDuration(Duration.ofMinutes(1))
                .putObjectRequest(
                        PutObjectRequest.builder()
                                .bucket("demo-bucket")
                                .key("avatar.png")
                                .contentType("image/png")
                                .build())
                .build();
    }
}
