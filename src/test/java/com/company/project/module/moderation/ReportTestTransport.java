package com.company.project.module.moderation;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import org.springframework.http.MediaType;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** Explicitly installed by the owned test launcher only; never an application bean. */
final class ReportTestTransport {
    static final int RESPONSE_LIMIT = 1024 * 1024;
    private static final String CONTEXT = ReportTestTransport.class.getName();
    private final Supplier<ReportTestProtocol.Connection> connection;

    ReportTestTransport() {
        this(ReportTestProtocol::current);
    }

    ReportTestTransport(Supplier<ReportTestProtocol.Connection> connection) {
        this.connection = connection;
    }

    Filter envelope() {
        return (request, response, chain) -> guard((HttpServletRequest) request, (HttpServletResponse) response, chain);
    }

    Filter body() {
        return (request, response, chain) -> read((HttpServletRequest) request, (HttpServletResponse) response, chain);
    }

    static boolean report(HttpServletRequest request) {
        return request.getRequestURI().matches("/api/v1/(reports(?:/.*)?|clans/[^/]+/reports(?:/.*)?)");
    }

    static int bodyLimit(HttpServletRequest request) {
        if (List.of("GET", "HEAD").contains(request.getMethod())) {
            return 0;
        }
        String path = request.getRequestURI();
        if (path.endsWith("/start-review")) {
            return 4096;
        }
        return path.endsWith("/conclusion") ? 16384 : 32768;
    }

    private void guard(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws IOException, ServletException {
        if (!report(request)) {
            chain.doFilter(request, response);
            return;
        }
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        ReportTestProtocol.Connection socket = connection.get();
        if (socket == null || !"127.0.0.1".equals(request.getRemoteAddr())) {
            deny(response, 503);
            return;
        }
        int rejected = envelopeStatus(request);
        if (rejected != 0) {
            if (hasBody(request)) {
                response.setHeader("Connection", "close");
            }
            deny(response, rejected);
            response.flushBuffer();
            if (hasBody(request)) {
                socket.rejectUnreadBody().run();
            }
            return;
        }
        long oldReadTimeout = socket.socket().getReadTimeout();
        Deadline execution = new Deadline(socket, 10000);
        Capture capture = new Capture(response);
        Context context = new Context(socket, execution);
        request.setAttribute(CONTEXT, context);
        try {
            try {
                chain.doFilter(request, capture);
            } catch (IOException | ServletException | RuntimeException failure) {
                if (!capture.overflow) {
                    throw failure;
                }
            }
            capture.finishWriter();
            if (!context.bodyRead && hasBody(request)) {
                response.setHeader("Connection", "close");
            }
            if (request.isAsyncStarted()) {
                socket.socket().close();
                return;
            }
            if (execution.expired() || socket.socket().isClosed()) {
                return;
            }
            if (capture.overflow) {
                response.resetBuffer();
                response.setHeader("Content-Length", null);
                response.setHeader("Content-Encoding", null);
                deny(response, 500);
            } else {
                response.setContentLength(capture.bytes.size());
                response.getOutputStream().write(capture.bytes.toByteArray());
            }
            response.flushBuffer();
        } finally {
            if (!context.bodyRead && hasBody(request) && !socket.socket().isClosed()) {
                // Stop body draining without triggering a second application error dispatch.
                if (response.isCommitted()) {
                    socket.rejectUnreadBody().run();
                } else {
                    socket.socket().close();
                }
            }
            execution.finish();
            request.removeAttribute(CONTEXT);
            socket.socket().setReadTimeout(oldReadTimeout);
        }
    }

    static int envelopeStatus(HttpServletRequest request) {
        if (request.getRequestURI().getBytes(StandardCharsets.UTF_8).length > 4096
                || request.getQueryString() != null && request.getQueryString().getBytes(StandardCharsets.UTF_8).length > 2048) {
            return 414;
        }
        int fields = 0;
        int total = 2;
        for (String name : Collections.list(request.getHeaderNames())) {
            for (String value : Collections.list(request.getHeaders(name))) {
                // Normalized fields; the raw combined request-line/header cap is in Tomcat.
                int length = name.length() + 2 + value.length() + 2;
                total += length;
                if (++fields > 64 || length > 8192 || total > 16384) {
                    return 431;
                }
            }
        }
        List<String> encoding = Collections.list(request.getHeaders("Content-Encoding"));
        if (encoding.size() > 1 || !encoding.isEmpty() && !"identity".equalsIgnoreCase(encoding.get(0))) {
            return 415;
        }
        String type = request.getContentType();
        if (type != null) {
            try {
                var media = MediaType.parseMediaType(type);
                if (media.getCharset() != null && !StandardCharsets.UTF_8.equals(media.getCharset())) {
                    return 415;
                }
            } catch (IllegalArgumentException failure) {
                return 415;
            }
        }
        return request.getContentLengthLong() > bodyLimit(request) ? (bodyLimit(request) == 0 ? 400 : 413) : 0;
    }

    private void read(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws IOException, ServletException {
        if (!report(request)) {
            chain.doFilter(request, response);
            return;
        }
        Context context = (Context) request.getAttribute(CONTEXT);
        if (context == null || context.execution.expired()) {
            deny(response, 503);
            return;
        }
        byte[] body;
        Deadline deadline = new Deadline(context.socket, 5000);
        try {
            context.socket.socket().setReadTimeout(2000);
            int limit = bodyLimit(request);
            var output = new ByteArrayOutputStream(Math.min(limit, 4096));
            var input = request.getInputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer, 0, Math.min(buffer.length, limit - output.size() + 1))) != -1) {
                if (deadline.expired() || context.execution.expired()) {
                    return;
                }
                if (count > limit - output.size()) {
                    deny(response, limit == 0 ? 400 : 413);
                    return;
                }
                output.write(buffer, 0, count);
            }
            context.bodyRead = true;
            if (deadline.finish() || context.execution.expired()) {
                return;
            }
            body = output.toByteArray();
            StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(body));
        } catch (CharacterCodingException failure) {
            deny(response, 400);
            return;
        } catch (IOException failure) {
            context.socket.socket().close();
            return;
        } finally {
            deadline.finish();
        }
        chain.doFilter(new Body(request, body), response);
    }

    private static void deny(HttpServletResponse response, int status) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getOutputStream().write(errorBody(status));
    }

    private static byte[] errorBody(int status) {
        return ("{\"status\":" + status + ",\"errorCode\":\"REPORT_TEST_TRANSPORT_REJECTED\","
                + "\"message\":\"Test transport rejected request or response\"}").getBytes(StandardCharsets.US_ASCII);
    }

    private static boolean hasBody(HttpServletRequest request) {
        return request.getContentLengthLong() > 0 || request.getHeader("Transfer-Encoding") != null;
    }

    private static final class Context {
        private final ReportTestProtocol.Connection socket;
        private final Deadline execution;
        private boolean bodyRead;

        private Context(ReportTestProtocol.Connection socket, Deadline execution) {
            this.socket = socket;
            this.execution = execution;
        }
    }

    /** Cancellation and timeout are fenced so an old timer cannot close the next keep-alive request. */
    static final class Deadline {
        private final ReportTestProtocol.Connection connection;
        private final long until;
        private final ScheduledFuture<?> timer;
        private boolean finished;
        private boolean expired;

        Deadline(ReportTestProtocol.Connection connection, long milliseconds) {
            this.connection = connection;
            until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(milliseconds);
            timer = connection.scheduler().schedule(this::timeout, milliseconds, TimeUnit.MILLISECONDS);
        }

        synchronized void timeout() {
            if (!finished) {
                expired = true;
                connection.socket().close();
            }
        }

        synchronized boolean expired() {
            if (!finished && System.nanoTime() - until >= 0) {
                timeout();
            }
            return expired;
        }

        synchronized boolean finish() {
            expired();
            finished = true;
            timer.cancel(false);
            return expired;
        }
    }

    private static final class Body extends HttpServletRequestWrapper {
        private final byte[] bytes;

        private Body(HttpServletRequest request, byte[] bytes) {
            super(request);
            this.bytes = bytes;
        }

        @Override
        public String getCharacterEncoding() { return "UTF-8"; }

        @Override
        public long getContentLengthLong() { return bytes.length; }

        @Override
        public int getContentLength() { return bytes.length; }

        @Override
        public ServletInputStream getInputStream() {
            var input = new ByteArrayInputStream(bytes);
            return new ServletInputStream() {
                @Override
                public int read() { return input.read(); }

                @Override
                public int read(byte[] buffer, int offset, int length) { return input.read(buffer, offset, length); }

                @Override
                public boolean isFinished() { return input.available() == 0; }

                @Override
                public boolean isReady() { return true; }

                @Override
                public void setReadListener(ReadListener listener) { throw new IllegalStateException("Synchronous test only"); }
            };
        }

        @Override
        public BufferedReader getReader() { return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8)); }

        @Override
        public boolean isAsyncSupported() { return false; }
    }

    static final class Capture extends HttpServletResponseWrapper {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private boolean overflow;
        private boolean streaming;
        private PrintWriter writer;
        private final ServletOutputStream stream = new ServletOutputStream() {
            @Override
            public boolean isReady() { return true; }

            @Override
            public void setWriteListener(WriteListener listener) { throw new IllegalStateException("Synchronous test only"); }

            @Override
            public void write(int value) throws IOException { write(new byte[]{(byte) value}, 0, 1); }

            @Override
            public void write(byte[] buffer, int offset, int length) throws IOException {
                if (overflow || length > RESPONSE_LIMIT - bytes.size()) {
                    overflow = true;
                    throw new IOException("Test response budget exceeded");
                }
                bytes.write(buffer, offset, length);
            }
        };

        Capture(HttpServletResponse response) { super(response); }

        @Override
        public ServletOutputStream getOutputStream() {
            if (writer != null) { throw new IllegalStateException("Writer already selected"); }
            streaming = true;
            return stream;
        }

        @Override
        public PrintWriter getWriter() {
            if (streaming) { throw new IllegalStateException("Stream already selected"); }
            if (writer == null) { writer = new PrintWriter(new OutputStreamWriter(stream, StandardCharsets.UTF_8)); }
            return writer;
        }

        void finishWriter() { if (writer != null) { writer.flush(); } }

        @Override
        public void flushBuffer() { finishWriter(); }

        @Override
        public void resetBuffer() { finishWriter(); bytes.reset(); }

        @Override
        public void reset() {
            resetBuffer();
            super.reset();
            writer = null;
            streaming = false;
            setHeader("Cache-Control", "no-store");
            setHeader("Referrer-Policy", "no-referrer");
        }

        @Override
        public void setContentLength(int length) { setContentLengthLong(length); }

        @Override
        public void setContentLengthLong(long length) { if (length > RESPONSE_LIMIT) { overflow = true; } }

        @Override
        public void sendError(int status) throws IOException {
            resetBuffer();
            setStatus(status);
            setContentType("application/json");
            setCharacterEncoding("UTF-8");
            stream.write(errorBody(status));
        }

        @Override
        public void sendError(int status, String message) throws IOException { sendError(status); }

        @Override
        public void sendRedirect(String location) { resetBuffer(); setStatus(302); setHeader("Location", location); }
    }
}
