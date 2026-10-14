package com.company.project.module.website;

import com.company.project.module.website.support.LocalSharingTransport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class LocalSharingTransportTest {
    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/clans/1/website", "/api/v1/clans/0001/website", "/api/v1/clans/1/website;matrix=x", "/api/v1/clans/1/%77ebsite"})
    void aliasesCannotBypassWebsiteByteLimit(String uri) throws Exception {
        MockHttpServletRequest request = request(uri, "POST", new byte[65537]);
        rejected(request, 413);
    }

    @Test
    void exchangeAndPostLimitsAreMeasuredInBytesBeforeStringConversion() throws Exception {
        rejected(request("/api/v1/public/clan-websites/synthetic/access", "POST", new byte[4097]), 413);
        rejected(request("/api/v1/clans/1/website/posts", "POST", new byte[1048577]), 413);
        byte[] bytes = "Synthetic tiếng Việt".getBytes(StandardCharsets.UTF_8);
        var req = request("/api/v1/clans/1/website/posts", "POST", bytes);
        var response = new MockHttpServletResponse();
        new LocalSharingTransport().doFilter(req, response, (r, s) -> assertThat(r.getInputStream().readAllBytes()).isEqualTo(bytes));
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void compressedGetBodyAndNonLoopbackAreRejectedWithoutCallingChain() throws Exception {
        var compressed = request("/api/v1/clans/1/website", "POST", new byte[1]);
        compressed.addHeader("Content-Encoding", "gzip");
        rejected(compressed, 415);
        rejected(request("/api/v1/public/clan-websites/synthetic", "GET", new byte[1]), 400);
        var foreign = request("/api/v1/public/clan-websites/synthetic", "GET", new byte[0]);
        foreign.setRemoteAddr("192.0.2.1");
        rejected(foreign, 503);
    }

    @Test
    void unrelatedModuleIsNotWrappedOrLimited() throws Exception {
        var req = request("/api/v1/auth/register", "POST", new byte[65537]);
        var response = new MockHttpServletResponse();
        new LocalSharingTransport().doFilter(req, response, (r, s) -> assertThat(r).isSameAs(req));
        assertThat(response.getStatus()).isEqualTo(200);
    }

    private MockHttpServletRequest request(String path, String method, byte[] content) {
        var request = new MockHttpServletRequest(method, path);
        request.setRemoteAddr("127.0.0.1");
        request.setContent(content);
        return request;
    }

    private void rejected(MockHttpServletRequest request, int status) throws Exception {
        var response = new MockHttpServletResponse();
        var calls = new AtomicInteger();
        new LocalSharingTransport().doFilter(request, response, (r, s) -> calls.incrementAndGet());
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getContentAsString()).contains("\"status\":" + status).doesNotContain("email", "token", "password");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(calls).hasValue(0);
    }
}
