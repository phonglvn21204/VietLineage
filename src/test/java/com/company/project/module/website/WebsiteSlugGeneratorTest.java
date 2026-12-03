package com.company.project.module.website;

import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.website.support.WebsiteSlugGenerator;
import org.junit.jupiter.api.Test;

class WebsiteSlugGeneratorTest {
    @Test
    void createsStableVietnameseSlugAndHandlesEmptyInput() {
        assertThat(WebsiteSlugGenerator.slugify("  Nguyễn-Đình / Họ  ")).isEqualTo("nguyen-dinh-ho");
        assertThat(WebsiteSlugGenerator.slugify("đỗ")).isEqualTo("clan-do");
        assertThat(WebsiteSlugGenerator.slugify(null)).isEqualTo("clan");
        assertThat(WebsiteSlugGenerator.slugify("   ")).isEqualTo("clan");
    }

    @Test
    void prefixesVeryShortSlugsAndProtectsReservedNames() {
        assertThat(WebsiteSlugGenerator.slugify("A")).isEqualTo("clan-a");
        assertThat(WebsiteSlugGenerator.slugify("API")).isEqualTo("api-clan");
        assertThat(WebsiteSlugGenerator.slugify("---")).isEqualTo("clan");
    }

    @Test
    void collapsesSeparatorsAndTruncatesWithoutTrailingHyphen() {
        assertThat(WebsiteSlugGenerator.slugify("  A---B___C  ")).isEqualTo("a-b-c");

        String slug = WebsiteSlugGenerator.slugify("a".repeat(64) + "!!!");
        assertThat(slug).hasSize(63).doesNotEndWith("-");
    }
}
