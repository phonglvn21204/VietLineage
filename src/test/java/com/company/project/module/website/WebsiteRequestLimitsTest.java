package com.company.project.module.website;

import com.company.project.module.website.support.WebsiteRequestLimits;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.assertThat;

class WebsiteRequestLimitsTest {
    @Test
    void deployedFilterAcceptsRemotePeersButBoundsChunkedBodies() throws Exception {
        var filter = new WebsiteRequestLimits();
        var request = new MockHttpServletRequest("POST", "/api/v1/public/clan-websites/test/access") {
            @Override
            public long getContentLengthLong() {
                return -1;
            }
        };
        request.setRemoteAddr("192.0.2.1");
        request.setContent(new byte[4097]);
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (r, s) -> { throw new AssertionError("Oversized body reached MVC"); });
        assertThat(response.getStatus()).isEqualTo(413);
        request.setContent(new byte[]{1, 2});
        response = new MockHttpServletResponse();
        filter.doFilter(request, response, (r, s) -> assertThat(r.getInputStream().readAllBytes()).containsExactly((byte) 1, (byte) 2));
        assertThat(response.getStatus()).isEqualTo(200);
    }
}
