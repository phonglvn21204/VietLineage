package com.company.project.module.auth.support;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RefreshCookieSupportTest {
    @Test
    void extractsWritesAndClearsHttpOnlyRefreshCookie() {
        RefreshCookieSupport support =
                new RefreshCookieSupport("refresh", true, "Strict", "/auth", 60_000L);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new jakarta.servlet.http.Cookie("refresh", "token-123"));
        assertThat(support.extractRefreshCookie(request)).isEqualTo("token-123");
        assertThat(support.extractRefreshCookie(null)).isNull();

        MockHttpServletResponse response = new MockHttpServletResponse();
        support.addRefreshCookie(response, "token-123");
        assertThat(response.getHeader("Set-Cookie"))
                .contains("refresh=token-123", "HttpOnly", "Secure", "SameSite=Strict", "Path=/auth");

        support.clearRefreshCookie(response);
        assertThat(response.getHeaders("Set-Cookie").get(1)).contains("refresh=", "Max-Age=0");
    }

    @Test
    void ignoresMissingCookieInputs() {
        RefreshCookieSupport support = new RefreshCookieSupport("refresh", false, "Lax", "/auth", -1L);
        MockHttpServletRequest request = new MockHttpServletRequest();
        assertThat(support.extractRefreshCookie(request)).isNull();
        MockHttpServletResponse response = new MockHttpServletResponse();
        support.addRefreshCookie(response, "");
        support.addRefreshCookie(null, "token");
        support.clearRefreshCookie(null);
        assertThat(response.getHeader("Set-Cookie")).isNull();
    }
}
