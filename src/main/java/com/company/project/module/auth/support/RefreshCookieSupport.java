package com.company.project.module.auth.support;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.util.WebUtils;

/**
 * Builds and writes the HttpOnly refresh-token cookie on auth responses.
 */
@Component
public class RefreshCookieSupport {

    private final String cookieName;
    private final boolean secure;
    private final String sameSite;
    private final String path;
    private final long refreshExpirationMs;

    public RefreshCookieSupport(
            @Value("${app.auth.refresh-cookie.name:vl_refresh_token}") String cookieName,
            @Value("${app.auth.refresh-cookie.secure:false}") boolean secure,
            @Value("${app.auth.refresh-cookie.same-site:Lax}") String sameSite,
            @Value("${app.auth.refresh-cookie.path:/api/v1/auth}") String path,
            @Value("${app.jwt.refresh-expiration:604800000}") long refreshExpirationMs) {
        this.cookieName = cookieName;
        this.secure = secure;
        this.sameSite = sameSite;
        this.path = path;
        this.refreshExpirationMs = refreshExpirationMs;
    }

    public String extractRefreshCookie(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        Cookie cookie = WebUtils.getCookie(request, cookieName);
        if (cookie == null || !StringUtils.hasText(cookie.getValue())) {
            return null;
        }
        return cookie.getValue();
    }

    public void addRefreshCookie(HttpServletResponse response, String refreshToken) {
        if (response == null || refreshToken == null || refreshToken.isBlank()) {
            return;
        }
        ResponseCookie cookie = baseBuilder(refreshToken)
                .maxAge(Duration.ofMillis(Math.max(0L, refreshExpirationMs)))
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public void clearRefreshCookie(HttpServletResponse response) {
        if (response == null) {
            return;
        }
        ResponseCookie cookie = baseBuilder("")
                .maxAge(Duration.ZERO)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private ResponseCookie.ResponseCookieBuilder baseBuilder(String value) {
        return ResponseCookie.from(cookieName, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite(sameSite)
                .path(path);
    }
}
