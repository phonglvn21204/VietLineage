package com.company.project.module.storage.support;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ServiceUnavailableException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.io.ByteArrayInputStream;
import java.net.URI;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WebsiteMediaObjectsDecisionBoundaryTest {
    private static final String PENDING =
            "website-media-pending/12/00000000-0000-0000-0000-000000000001.pdf";
    private static final String SEALED =
            "website-media/12/00000000-0000-0000-0000-000000000002.pdf";
    private static final byte[] PDF = {'%', 'P', 'D', 'F', '-', '1', '.', '7'};
    private S3Presigner signer;

    @AfterEach
    void closeSigner() {
        if (signer != null) {
            signer.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "NOT_CONFIRMED", "BLANK_PRIVATE", "SAME_BUCKET", "BLANK_ACCESS", "BLANK_SECRET"
    })
    void unconfiguredPrivateStorageRejectsOperationsBeforeContactingS3(String scenario) {
        S3Client client = mock(S3Client.class);
        signer = signer();
        boolean confirmed = true;
        String privateBucket = "private-test";
        String publicBucket = "public-test";
        String access = "access";
        String secret = "secret";
        switch (scenario) {
            case "NOT_CONFIRMED" -> confirmed = false;
            case "BLANK_PRIVATE" -> privateBucket = " ";
            case "SAME_BUCKET" -> publicBucket = privateBucket;
            case "BLANK_ACCESS" -> access = "";
            case "BLANK_SECRET" -> secret = "";
            default -> throw new IllegalArgumentException(scenario);
        }
        WebsiteMediaObjects storage = new WebsiteMediaObjects(
                signer, client, privateBucket, publicBucket, access, secret, confirmed);

        assertThatThrownBy(() -> storage.download(SEALED, "application/pdf", false))
                .isInstanceOf(ServiceUnavailableException.class);
        verifyNoInteractions(client);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "NULL", "WRONG_PREFIX", "ZERO_SCOPE", "UPPERCASE_UUID", "BAD_EXTENSION", "MISSING_EXTENSION"
    })
    void pendingObjectKeyMustStayInsideCanonicalWebsiteScope(String scenario) {
        WebsiteMediaObjects storage = configured(mock(S3Client.class));
        String key = switch (scenario) {
            case "NULL" -> null;
            case "WRONG_PREFIX" -> SEALED;
            case "ZERO_SCOPE" -> "website-media-pending/0/00000000-0000-0000-0000-000000000001.pdf";
            case "UPPERCASE_UUID" -> "website-media-pending/12/AAAAAAAA-0000-0000-0000-000000000001.pdf";
            case "BAD_EXTENSION" -> "website-media-pending/12/00000000-0000-0000-0000-000000000001.exe";
            case "MISSING_EXTENSION" -> "website-media-pending/12/00000000-0000-0000-0000-000000000001";
            default -> throw new IllegalArgumentException(scenario);
        };

        assertThatThrownBy(() -> storage.upload(key, "application/pdf", 10))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Invalid website media object key");
    }

    @ParameterizedTest
    @ValueSource(strings = {"WRONG_PREFIX", "PENDING_KEY", "BAD_EXTENSION"})
    void sealedDownloadKeyCannotAddressPendingOrForeignObjects(String scenario) {
        WebsiteMediaObjects storage = configured(mock(S3Client.class));
        String key = switch (scenario) {
            case "WRONG_PREFIX" -> "other/12/00000000-0000-0000-0000-000000000001.pdf";
            case "PENDING_KEY" -> PENDING;
            case "BAD_EXTENSION" -> "website-media/12/00000000-0000-0000-0000-000000000001.exe";
            default -> throw new IllegalArgumentException(scenario);
        };

        assertThatThrownBy(() -> storage.download(key, "application/pdf", true))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void sealingAcrossWebsiteScopesIsRejectedBeforeReadingStorage() {
        S3Client client = mock(S3Client.class);
        WebsiteMediaObjects storage = configured(client);
        String foreign =
                "website-media/13/00000000-0000-0000-0000-000000000002.pdf";

        assertThatThrownBy(() -> storage.seal(PENDING, foreign, "application/pdf", PDF.length))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Invalid website media object scope");
        verifyNoInteractions(client);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "NULL_LENGTH", "WRONG_LENGTH", "WRONG_MIME", "NULL_ETAG", "BLANK_ETAG"
    })
    void sourceMetadataMismatchNeverReadsOrCopiesObject(String scenario) {
        S3Client client = mock(S3Client.class);
        WebsiteMediaObjects storage = configured(client);
        HeadObjectResponse.Builder head = HeadObjectResponse.builder()
                .contentLength((long) PDF.length)
                .contentType("application/pdf")
                .eTag("etag");
        switch (scenario) {
            case "NULL_LENGTH" -> head.contentLength((Long) null);
            case "WRONG_LENGTH" -> head.contentLength((long) PDF.length + 1);
            case "WRONG_MIME" -> head.contentType("image/png");
            case "NULL_ETAG" -> head.eTag(null);
            case "BLANK_ETAG" -> head.eTag(" ");
            default -> throw new IllegalArgumentException(scenario);
        }
        when(client.headObject(any(HeadObjectRequest.class))).thenReturn(head.build());

        assertThatThrownBy(() -> storage.seal(PENDING, SEALED, "application/pdf", PDF.length))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo("WEBSITE_MEDIA_FILE_MISMATCH");
        verify(client, never()).getObject(any(GetObjectRequest.class));
        verify(client, never()).copyObject(any(software.amazon.awssdk.services.s3.model.CopyObjectRequest.class));
    }

    @Test
    void sealedObjectMetadataIsRecheckedAfterConditionalCopy() {
        S3Client client = mock(S3Client.class);
        WebsiteMediaObjects storage = configured(client);
        when(client.headObject(any(HeadObjectRequest.class)))
                .thenReturn(
                        HeadObjectResponse.builder()
                                .contentLength((long) PDF.length)
                                .contentType("application/pdf")
                                .eTag("etag")
                                .build(),
                        HeadObjectResponse.builder()
                                .contentLength((long) PDF.length + 1)
                                .contentType("application/pdf")
                                .eTag("sealed")
                                .build());
        when(client.getObject(any(GetObjectRequest.class))).thenReturn(
                new ResponseInputStream<>(
                        GetObjectResponse.builder().build(),
                        AbortableInputStream.create(new ByteArrayInputStream(PDF))));

        assertThatThrownBy(() -> storage.seal(PENDING, SEALED, "application/pdf", PDF.length))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo("WEBSITE_MEDIA_FILE_MISMATCH");
        verify(client).copyObject(any(software.amazon.awssdk.services.s3.model.CopyObjectRequest.class));
    }

    @Test
    void storageFailuresAreHiddenBehindServiceUnavailable() {
        S3Client client = mock(S3Client.class);
        WebsiteMediaObjects storage = configured(client);
        when(client.headObject(any(HeadObjectRequest.class)))
                .thenThrow(new IllegalStateException("synthetic storage detail"));

        assertThatThrownBy(() -> storage.seal(PENDING, SEALED, "application/pdf", PDF.length))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessage("Website media storage is unavailable")
                .hasMessageNotContaining("synthetic");
    }

    private WebsiteMediaObjects configured(S3Client client) {
        signer = signer();
        return new WebsiteMediaObjects(
                signer, client, "private-test", "public-test", "access", "secret", true);
    }

    private S3Presigner signer() {
        return S3Presigner.builder()
                .region(Region.US_EAST_1)
                .endpointOverride(URI.create("https://s3.invalid"))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create("test", "test")))
                .build();
    }
}
