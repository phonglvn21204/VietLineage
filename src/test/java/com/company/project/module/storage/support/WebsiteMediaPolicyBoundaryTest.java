package com.company.project.module.storage.support;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.media.enums.MediaType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebsiteMediaPolicyBoundaryTest {
    static Stream<Arguments> formats() {
        return Stream.of(
                Arguments.of("image/jpeg", ".jpg", MediaType.IMAGE, 10485760L, new byte[]{-1, -40, -1}, new int[]{0, 1, 2}),
                Arguments.of("image/png", ".png", MediaType.IMAGE, 10485760L, new byte[]{-119, 80, 78, 71, 13, 10, 26, 10}, new int[]{0, 1, 2, 3, 4, 5, 6, 7}),
                Arguments.of("image/webp", ".webp", MediaType.IMAGE, 10485760L, new byte[]{82, 73, 70, 70, 0, 0, 0, 0, 87, 69, 66, 80}, new int[]{0, 1, 2, 3, 8, 9, 10, 11}),
                Arguments.of("application/pdf", ".pdf", MediaType.DOCUMENT, 20971520L, new byte[]{37, 80, 68, 70, 45}, new int[]{0, 1, 2, 3, 4}),
                Arguments.of("video/mp4", ".mp4", MediaType.VIDEO, 104857600L, new byte[]{0, 0, 0, 0, 102, 116, 121, 112}, new int[]{4, 5, 6, 7}),
                Arguments.of("video/webm", ".webm", MediaType.VIDEO, 104857600L, new byte[]{26, 69, -33, -93}, new int[]{0, 1, 2, 3}));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("formats")
    void publishedFormatLimitsAndMinimumHeadersAreHonored(String mime, String extension,
            MediaType type, long max, byte[] header, int[] significantBytes) {
        assertThat(WebsiteMediaPolicy.extension(mime)).isEqualTo(extension);
        assertThat(WebsiteMediaPolicy.mediaType(mime)).isEqualTo(type);
        assertThat(WebsiteMediaPolicy.maxSizeBytes(mime)).isEqualTo(max);
        assertThatCode(() -> WebsiteMediaPolicy.validate(mime, 1)).doesNotThrowAnyException();
        assertThatCode(() -> WebsiteMediaPolicy.validate(mime, max)).doesNotThrowAnyException();
        assertThatThrownBy(() -> WebsiteMediaPolicy.validate(mime, 0)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> WebsiteMediaPolicy.validate(mime, max + 1)).isInstanceOf(BadRequestException.class);
        assertThat(WebsiteMediaPolicy.signature(header, mime)).isTrue();
        assertThat(WebsiteMediaPolicy.signature(Arrays.copyOf(header, header.length - 1), mime)).isFalse();
    }

    static Stream<Arguments> damagedHeaders() {
        List<Arguments> cases = new ArrayList<>();
        formats().forEach(format -> {
            Object[] values = format.get();
            byte[] header = (byte[]) values[4];
            for (int position : (int[]) values[5]) {
                byte[] corrupted = header.clone();
                corrupted[position] ^= 1;
                cases.add(Arguments.of(values[0], position, corrupted));
            }
        });
        return cases.stream();
    }

    @ParameterizedTest(name = "{0}, byte {1}")
    @MethodSource("damagedHeaders")
    void everyRequiredMagicByteRejectsAContradictoryContentType(String mime, int position, byte[] bytes) {
        assertThat(WebsiteMediaPolicy.signature(bytes, mime)).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"text/html", "image/gif", "IMAGE/PNG", "image/png; charset=utf-8"})
    void unsupportedTypesNeverGainUploadCapabilities(String mime) {
        assertThatThrownBy(() -> WebsiteMediaPolicy.validate(mime, 1)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> WebsiteMediaPolicy.extension(mime)).isInstanceOf(BadRequestException.class);
        assertThat(WebsiteMediaPolicy.signature(new byte[16], mime)).isFalse();
    }

    @Test
    void absentContentCannotPassTheHeaderCheck() {
        assertThat(WebsiteMediaPolicy.signature(null, "image/png")).isFalse();
        assertThat(WebsiteMediaPolicy.signature(new byte[0], "image/png")).isFalse();
    }
}
