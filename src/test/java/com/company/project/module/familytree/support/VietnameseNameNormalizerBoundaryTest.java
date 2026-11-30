package com.company.project.module.familytree.support;

import com.company.project.common.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VietnameseNameNormalizerBoundaryTest {
    @Test
    void displayAcceptsExactly255Characters() {
        String name = "A".repeat(255);
        assertThat(VietnameseNameNormalizer.display(name)).isEqualTo(name);
    }

    @Test
    void displayRejects256Characters() {
        assertThatThrownBy(() -> VietnameseNameNormalizer.display("A".repeat(256)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void displayRejectsNull() {
        assertThatThrownBy(() -> VietnameseNameNormalizer.display(null))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void searchReturnsEmptyForNull() {
        assertThat(VietnameseNameNormalizer.search(null)).isEmpty();
    }

    @Test
    void displayAppliesLengthLimitAfterWhitespaceNormalization() {
        String name = "A".repeat(255);
        assertThat(VietnameseNameNormalizer.display("  " + name + "  ")).isEqualTo(name);
    }
}
