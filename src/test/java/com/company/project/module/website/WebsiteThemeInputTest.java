package com.company.project.module.website;

import com.company.project.module.website.dto.request.CreateWebsiteRequest;
import com.company.project.module.website.dto.request.UpdateWebsiteRequest;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.validator.WebsiteThemeInput;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebsiteThemeInputTest {
    @Test
    void websiteCommandsDistinguishOmittedThemeAndExplicitSelection() {
        assertThat(CreateWebsiteRequest.parse("{\"slug\":\"abc\",\"title\":\"Title\",\"description\":\"Description\"}").theme()).isEqualTo("DEFAULT");
        assertThat(UpdateWebsiteRequest.parse("{\"version\":0,\"title\":\"New\"}").theme()).isNull();
        assertThat(UpdateWebsiteRequest.parse("{\"version\":0,\"theme\":\"CUSTOM_2026\"}").theme()).isEqualTo("CUSTOM_2026");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "lowercase", " DEFAULT", "A-B", "<script>", "ĐỎ", "A/B"})
    void invalidThemeCode(String code) {
        assertThatThrownBy(() -> WebsiteThemeInput.code(code)).isInstanceOf(WebsiteException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:alert(1)", "data:image/svg+xml,test", "http://example.test/a.png",
            "https://user:password@example.test/a.png", "//example.test/a.png", "https://example.test/a.png#x",
            "https://example.test/a\nb.png"})
    void imageUrlsCannotCarryExecutableSchemesOrCredentials(String url) {
        assertThatThrownBy(() -> WebsiteThemeInput.imageUrl(url)).isInstanceOf(WebsiteException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"version\":0}", "{\"version\":0,\"active\":null}",
            "{\"version\":0,\"configuration\":null}", "{\"version\":0,\"name\":null}",
            "{\"version\":0,\"active\":\"false\"}", "{\"version\":0,\"name\":\"one\",\"name\":\"two\"}",
            "{\"version\":0,\"code\":\"NEW_CODE\"}"})
    void patchRejectsNullsUnknownFieldsAndDuplicateKeys(String raw) {
        assertThatThrownBy(() -> WebsiteThemeInput.update(raw)).isInstanceOf(WebsiteException.class);
    }

    @Test
    void explicitNullClearsPreviewImageWhileOmissionPreservesIt() {
        assertThat(WebsiteThemeInput.update("{\"version\":0,\"previewImageUrl\":null}").previewImageProvided()).isTrue();
        assertThat(WebsiteThemeInput.update("{\"version\":0,\"name\":\"Renamed\"}").previewImageProvided()).isFalse();
        WebsiteThemeInput.imageUrl("https://assets.example.test/themes/cover.webp");
        WebsiteThemeInput.layout("CO_TRANG");
        assertThatThrownBy(() -> WebsiteThemeInput.color("red;display:none")).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> WebsiteThemeInput.layout("CUSTOM_HTML")).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> WebsiteThemeInput.font("https://example.test/font.ttf")).isInstanceOf(WebsiteException.class);
    }
}
