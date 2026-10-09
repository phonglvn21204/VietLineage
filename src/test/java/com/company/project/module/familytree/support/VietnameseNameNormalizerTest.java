package com.company.project.module.familytree.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.common.exception.BadRequestException;

import org.junit.jupiter.api.Test;

class VietnameseNameNormalizerTest {
    @Test
    void normalizationIsUnicodeAndHandlesD() {
        assertThat(VietnameseNameNormalizer.search("  ĐẶNG\u00a0 Thị\tÁnh "))
                .isEqualTo("dang thi anh");
    }

    @Test
    void originalDisplayPreservesAccentsAndComposesUnicode() {
        assertThat(VietnameseNameNormalizer.display("  Nguye\u0302\u0303n   An "))
                .isEqualTo("Nguyễn An");
    }

    @Test
    void singleCharacterAndEthnicNamesAreValid() {
        assertThat(VietnameseNameNormalizer.display("Đ")).isEqualTo("Đ");
        assertThat(VietnameseNameNormalizer.display("H'Briu Niê")).isEqualTo("H'Briu Niê");
    }

    @Test
    void emptyOrControlCharacterNamesAreInvalid() {
        assertThatThrownBy(() -> VietnameseNameNormalizer.display("  "))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> VietnameseNameNormalizer.display("An\u0000"))
                .isInstanceOf(BadRequestException.class);
    }
}
