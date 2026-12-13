package com.company.project.module.website;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.validator.WebsiteThemeInput;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class WebsiteThemeInputDecisionBoundaryTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void scalarValidatorsAcceptDocumentedValuesAndRejectBoundaries() {
        assertThat(WebsiteThemeInput.code("A")).isEqualTo("A");
        assertThat(WebsiteThemeInput.code("THEME_1")).isEqualTo("THEME_1");
        assertInvalid(() -> WebsiteThemeInput.code(null));
        assertInvalid(() -> WebsiteThemeInput.code("lower"));
        assertInvalid(() -> WebsiteThemeInput.code("A".repeat(65)));

        WebsiteThemeInput.layout("DEFAULT");
        WebsiteThemeInput.layout("CO_TRANG");
        assertInvalid(() -> WebsiteThemeInput.layout(null));
        assertInvalid(() -> WebsiteThemeInput.layout("OTHER"));

        WebsiteThemeInput.font("BE_VIETNAM_PRO");
        WebsiteThemeInput.font("SERIF");
        assertInvalid(() -> WebsiteThemeInput.font(null));
        assertInvalid(() -> WebsiteThemeInput.font("SANS"));

        WebsiteThemeInput.color("#00ffAA");
        assertInvalid(() -> WebsiteThemeInput.color(null));
        assertInvalid(() -> WebsiteThemeInput.color("00ffAA"));
        assertInvalid(() -> WebsiteThemeInput.color("#GG0000"));
    }

    @Test
    void imageUrlAllowsNullAndStrictCredentialFreeHttpsOnly() {
        WebsiteThemeInput.imageUrl(null);
        WebsiteThemeInput.imageUrl("https://example.test/image.png");

        for (String value : new String[]{
                "", " ", "http://example.test/a", "https:/missing-host",
                "https://user@example.test/a", "https://example.test/a#fragment",
                "https://example.test/a b", "https://example.test/a\n"
        }) {
            assertInvalid(() -> WebsiteThemeInput.imageUrl(value));
        }
        assertInvalid(() -> WebsiteThemeInput.imageUrl("https://example.test/" + "x".repeat(2048)));
    }

    @Test
    void requiredConfigurationAndPagingRejectInvalidShapes() {
        assertInvalid(() -> WebsiteThemeInput.requiredConfiguration(null));
        WebsiteThemeInput.page(0, 1);
        WebsiteThemeInput.page(100, 100);
        assertInvalid(() -> WebsiteThemeInput.page(-1, 20));
        assertInvalid(() -> WebsiteThemeInput.page(0, 0));
        assertInvalid(() -> WebsiteThemeInput.page(0, 101));
        assertInvalid(() -> WebsiteThemeInput.page(Integer.MAX_VALUE, 2));
    }

    @Test
    void configurationRejectsNonobjectUnknownAndMissingRequiredFields() throws Exception {
        assertInvalid(() -> WebsiteThemeInput.configuration(null));
        var array = json.readTree("[]");
        var unknownField = json.readTree("{\"unknown\":1}");
        var missingFields = json.readTree("{\"layout\":\"DEFAULT\"}");
        assertInvalid(() -> WebsiteThemeInput.configuration(array));
        assertInvalid(() -> WebsiteThemeInput.configuration(unknownField));
        assertInvalid(() -> WebsiteThemeInput.configuration(missingFields));

        var config = WebsiteThemeInput.configuration(json.readTree("""
                {"layout":"DEFAULT","font":"SERIF","primaryColor":"#000000",
                 "backgroundColor":"#ffffff","textColor":"#111111","accentColor":"#abcdef",
                 "backgroundImageUrl":null}
                """));
        assertThat(config.layout()).isEqualTo("DEFAULT");
        assertThat(config.backgroundImageUrl()).isNull();
    }

    @Test
    void createDefaultsActiveAndParsesOptionalPreview() {
        var request = WebsiteThemeInput.create("""
                {"code":"THEME","name":"Theme","description":"Description",
                 "previewImageUrl":null,
                 "configuration":{"layout":"DEFAULT","font":"SERIF","primaryColor":"#000000",
                 "backgroundColor":"#ffffff","textColor":"#111111","accentColor":"#abcdef"}}
                """);
        assertThat(request.active()).isTrue();
        assertThat(request.previewImageUrl()).isNull();
    }

    @Test
    void updateDistinguishesOmittedAndExplicitNullPreviewAndValidatesBoolean() {
        var request = WebsiteThemeInput.update("{\"version\":0,\"previewImageUrl\":null}");
        assertThat(request.previewImageProvided()).isTrue();
        assertThat(request.previewImageUrl()).isNull();

        assertInvalid(() -> WebsiteThemeInput.update("{\"version\":0,\"active\":\"true\"}"));
    }

    private void assertInvalid(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(WebsiteException.class);
    }
}
