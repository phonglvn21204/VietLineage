package com.company.project.module.website.support;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.server.PathContainer;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Bounded website bodies, before MVC converts them to strings. */
public class WebsiteRequestLimits extends OncePerRequestFilter {
    private static final PathPattern MANAGEMENT = PathPatternParser.defaultInstance.parse("/api/v1/clans/{id}/website/{*rest}");
    private static final PathPattern GUEST = PathPatternParser.defaultInstance.parse("/api/v1/public/clan-websites/{slug}/{*rest}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        PathContainer path = PathContainer.parsePath(request.getRequestURI().substring(request.getContextPath().length()));
        var managed = MANAGEMENT.matchAndExtract(path);
        var guest = GUEST.matchAndExtract(path);
        if (managed == null && guest == null) {
            chain.doFilter(request, response);
            return;
        }
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        if (!acceptsPeer(request.getRemoteAddr())) {
            deny(response, 503);
            return;
        }
        String encoding = request.getHeader("Content-Encoding");
        if (encoding != null && !"identity".equalsIgnoreCase(encoding)) {
            deny(response, 415);
            return;
        }
        String rest = (managed == null ? guest : managed).getUriVariables().get("rest");
        int limit = guest != null && "/access".equals(rest) ? 4096 : 65536;
        if (managed != null && ("/posts".equals(rest) || rest.matches("/posts/[^/]+"))) {
            limit = 1048576;
        }
        boolean reading = "GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod());
        if (reading) {
            limit = 0;
        }
        if (request.getContentLengthLong() > limit) {
            deny(response, reading ? 400 : 413);
            return;
        }
        byte[] body;
        try {
            var output = new ByteArrayOutputStream(Math.min(limit, 8192));
            byte[] buffer = new byte[4096];
            var input = request.getInputStream();
            int count;
            while ((count = input.read(buffer, 0, Math.min(buffer.length, limit - output.size() + 1))) != -1) {
                if (count > limit - output.size()) {
                    deny(response, reading ? 400 : 413);
                    return;
                }
                output.write(buffer, 0, count);
            }
            body = output.toByteArray();
        } catch (IOException failure) {
            deny(response, 408);
            return;
        }
        chain.doFilter(new Body(request, body), response);
    }

    protected boolean acceptsPeer(String peer) {
        return true;
    }

    private void deny(HttpServletResponse response, int status) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"status\":" + status + ",\"message\":\"Website request rejected\"}");
    }

    private static final class Body extends HttpServletRequestWrapper {
        private final byte[] bytes;

        private Body(HttpServletRequest request, byte[] bytes) {
            super(request);
            this.bytes = bytes;
        }

        @Override
        public ServletInputStream getInputStream() {
            var input = new ByteArrayInputStream(bytes);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return input.read();
                }

                @Override
                public int read(byte[] buffer, int offset, int length) {
                    return input.read(buffer, offset, length);
                }

                @Override
                public boolean isFinished() {
                    return input.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new IllegalStateException("Synchronous request required");
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }
    }
}
