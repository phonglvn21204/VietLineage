package com.company.project.module.storage.support;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ServiceUnavailableException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PrivateFinancialObjectsBoundaryTest {
    private static final String SOURCE = "private/donation/pending/1/00000000-0000-0000-0000-000000000001";
    private static final String TARGET = "private/donation/sealed/1/00000000-0000-0000-0000-000000000002";
    private final S3Client client = mock(S3Client.class);
    private final S3Presigner signer = mock(S3Presigner.class);
    private final PrivateFinancialObjects storage = configured("private-test", "public-test", "test", "test", true);

    private PrivateFinancialObjects configured(String bucket, String publicBucket, String access, String secret, boolean confirmed) {
        return new PrivateFinancialObjects(client, signer, bucket, publicBucket, access, secret, confirmed);
    }

    static Stream<Arguments> contentCases() {
        List<Arguments> cases = new ArrayList<>();
        WebsiteMediaPolicyBoundaryTest.formats().filter(a -> !a.get()[0].toString().startsWith("video/")).forEach(a -> {
            String mime = (String) a.get()[0];
            byte[] valid = Arrays.copyOf((byte[]) a.get()[4], Math.max(8, ((byte[]) a.get()[4]).length));
            cases.add(Arguments.of(mime, "valid header", valid, true));
            cases.add(Arguments.of(mime, "truncated minimum header", Arrays.copyOf(valid, 7), false));
            for (int position : (int[]) a.get()[5]) {
                byte[] damaged = valid.clone();
                damaged[position] ^= 1;
                cases.add(Arguments.of(mime, "damaged byte " + position, damaged, false));
            }
        });
        return cases.stream();
    }

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("contentCases")
    void sealingChecksTheEntireRequiredFileHeaderBeforeCopy(String mime, String scenario, byte[] bytes, boolean valid) {
        var head = HeadObjectResponse.builder().contentLength((long) bytes.length).contentType(mime).eTag("revision-1").build();
        when(client.headObject(any(HeadObjectRequest.class))).thenReturn(head);
        when(client.getObject(any(GetObjectRequest.class))).thenReturn(new ResponseInputStream<>(
                GetObjectResponse.builder().build(), new ByteArrayInputStream(bytes)));
        if (valid) {
            assertThat(storage.seal(SOURCE, TARGET, mime, bytes.length)).isEqualTo(TARGET);
            verify(client).copyObject(any(CopyObjectRequest.class));
        } else {
            assertThatThrownBy(() -> storage.seal(SOURCE, TARGET, mime, bytes.length))
                    .isInstanceOf(BusinessException.class).hasMessage("Financial evidence differs");
            verify(client, never()).copyObject(any(CopyObjectRequest.class));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"NO_LENGTH", "WRONG_LENGTH", "NO_MIME", "WRONG_MIME", "NO_ETAG", "EMPTY_ETAG"})
    void inconsistentObjectMetadataIsRejectedBeforeReadingOrCopying(String scenario) {
        var head = HeadObjectResponse.builder().contentLength(8L).contentType("image/png").eTag("revision-1");
        switch (scenario) {
            case "NO_LENGTH" -> head.contentLength((Long) null);
            case "WRONG_LENGTH" -> head.contentLength(9L);
            case "NO_MIME" -> head.contentType((String) null);
            case "WRONG_MIME" -> head.contentType("text/html");
            case "NO_ETAG" -> head.eTag(null);
            case "EMPTY_ETAG" -> head.eTag(" ");
            default -> throw new IllegalArgumentException(scenario);
        }
        when(client.headObject(any(HeadObjectRequest.class))).thenReturn(head.build());
        assertThatThrownBy(() -> storage.seal(SOURCE, TARGET, "image/png", 8))
                .isInstanceOf(BusinessException.class).hasMessage("Financial evidence differs");
        verify(client, never()).getObject(any(GetObjectRequest.class));
        verify(client, never()).copyObject(any(CopyObjectRequest.class));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"private/donation/pending/0/00000000-0000-0000-0000-000000000001", "../pending", "private/donation/sealed/1/00000000-0000-0000-0000-000000000001"})
    void invalidPendingKeysCannotContactStorage(String key) {
        assertThatThrownBy(() -> storage.seal(key, TARGET, "image/png", 8)).isInstanceOf(BadRequestException.class);
        verifyNoInteractions(client, signer);
    }

    @ParameterizedTest
    @CsvSource(value = {"'',public,a,b,true", "same,same,a,b,true", "private,public,'',b,true", "private,public,a,'',true", "private,public,a,b,false"})
    void incompleteOrUnconfirmedConfigurationFailsClosed(String bucket, String publicBucket, String access,
            String secret, boolean confirmed) {
        var unavailable = configured(bucket, publicBucket, access, secret, confirmed);
        assertThat(unavailable.available()).isFalse();
        assertThatThrownBy(() -> unavailable.upload(SOURCE, "image/png", 8)).isInstanceOf(ServiceUnavailableException.class);
        assertThatThrownBy(() -> unavailable.download(TARGET)).isInstanceOf(ServiceUnavailableException.class);
        verifyNoInteractions(client, signer);
    }

    @Test
    void truncatedDownloadDoesNotProduceASealedResult() {
        when(client.headObject(any(HeadObjectRequest.class))).thenReturn(
                HeadObjectResponse.builder().contentLength(8L).contentType("image/png").eTag("r1").build());
        when(client.getObject(any(GetObjectRequest.class))).thenReturn(new ResponseInputStream<>(
                GetObjectResponse.builder().build(), new ByteArrayInputStream(new byte[7])));
        assertThatThrownBy(() -> storage.seal(SOURCE, TARGET, "image/png", 8))
                .isInstanceOf(BusinessException.class).hasMessage("Financial evidence differs");
        verify(client, never()).copyObject(any(CopyObjectRequest.class));
    }

    @Test
    void streamFailureBecomesAnAvailabilityErrorWithoutCopying() {
        when(client.headObject(any(HeadObjectRequest.class))).thenReturn(
                HeadObjectResponse.builder().contentLength(8L).contentType("image/png").eTag("r1").build());
        InputStream broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("synthetic storage transport failure");
            }
        };
        when(client.getObject(any(GetObjectRequest.class))).thenReturn(new ResponseInputStream<>(GetObjectResponse.builder().build(), broken));
        assertThatThrownBy(() -> storage.seal(SOURCE, TARGET, "image/png", 8)).isInstanceOf(ServiceUnavailableException.class);
        verify(client, never()).copyObject(any(CopyObjectRequest.class));
    }

    @Test
    void signerFailuresNeverReturnACapability() {
        assertThatThrownBy(() -> storage.upload(SOURCE, "image/png", 8)).isInstanceOf(ServiceUnavailableException.class);
        assertThatThrownBy(() -> storage.download(TARGET)).isInstanceOf(ServiceUnavailableException.class);
        verifyNoInteractions(client);
    }
}
