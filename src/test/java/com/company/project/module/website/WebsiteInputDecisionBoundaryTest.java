package com.company.project.module.website;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.support.WebsiteInput;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WebsiteInputDecisionBoundaryTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void parseRequiresBoundedNonemptyObjectAllowlistNoDuplicatesAndNoTrailingTokens() {
        assertInvalid(() -> WebsiteInput.parse(null, Set.of("x")));
        assertInvalid(() -> WebsiteInput.parse("x".repeat(16385), Set.of("x")));
        assertInvalid(() -> WebsiteInput.parse("[]", Set.of("x")));
        assertInvalid(() -> WebsiteInput.parse("{}", Set.of("x")));
        assertInvalid(() -> WebsiteInput.parse("{\"y\":1}", Set.of("x")));
        assertInvalid(() -> WebsiteInput.parse("{\"x\":1,\"x\":2}", Set.of("x")));
        assertInvalid(() -> WebsiteInput.parse("{\"x\":1}{}", Set.of("x")));
        assertThat(WebsiteInput.parse("{\"x\":1}", Set.of("x")).path("x").asInt()).isEqualTo(1);
    }

    @Test
    void textRequiresTextualTrimmedNonblankBoundedValue() {
        assertThat(WebsiteInput.text("  title  ", 10)).isEqualTo("title");
        assertThat(WebsiteInput.text(json.createObjectNode().put("title", " ok "), "title", 10)).isEqualTo("ok");
        assertInvalid(() -> WebsiteInput.text((String) null, 10));
        assertInvalid(() -> WebsiteInput.text(" ", 10));
        assertInvalid(() -> WebsiteInput.text("123456", 5));
        assertInvalid(() -> WebsiteInput.text(json.createObjectNode(), "title", 10));
        assertInvalid(() -> WebsiteInput.text(json.createObjectNode().put("title", 1), "title", 10));
    }

    @Test
    void slugRejectsNullShortLongMalformedAndReservedValues() {
        assertThat(WebsiteInput.slug("family-site")).isEqualTo("family-site");
        for (String value : new String[]{null, "ab", "Aaa", "-abc", "abc-", "a--b", "admin", "api", "posts"}) {
            assertInvalid(() -> WebsiteInput.slug(value));
        }
        assertInvalid(() -> WebsiteInput.slug("x".repeat(64)));
        assertThat(WebsiteInput.slug("abc", 3)).isEqualTo("abc");
    }

    @Test
    void versionRequiresNonnegativeIntegralLong() {
        assertThat(WebsiteInput.version(json.createObjectNode().put("version", 0))).isZero();
        assertInvalid(() -> WebsiteInput.version(json.createObjectNode()));
        assertInvalid(() -> WebsiteInput.version(json.createObjectNode().put("version", -1)));
        assertInvalid(() -> WebsiteInput.version(json.createObjectNode().put("version", 1.5)));
    }

    @Test
    void defaultsOnlyAllowsPrivateTextWhenVisibilityPresent() {
        WebsiteInput.defaults(json.createObjectNode());
        WebsiteInput.defaults(json.createObjectNode().put("visibility", "PRIVATE"));
        assertInvalid(() -> WebsiteInput.defaults(json.createObjectNode().put("visibility", "PUBLIC")));
        assertInvalid(() -> WebsiteInput.defaults(json.createObjectNode().put("visibility", 1)));
    }

    @Test
    void contentTypeRequiresJsonCompatibleType() {
        WebsiteInput.jsonContentType("application/json; charset=UTF-8");
        assertThatThrownBy(() -> WebsiteInput.jsonContentType(null)).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> WebsiteInput.jsonContentType("text/plain")).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> WebsiteInput.jsonContentType("not a type")).isInstanceOf(WebsiteException.class);
    }

    private void assertInvalid(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(WebsiteException.class);
    }
}
