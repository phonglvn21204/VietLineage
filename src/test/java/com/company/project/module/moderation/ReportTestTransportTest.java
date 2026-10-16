package com.company.project.module.moderation;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.tomcat.util.net.SocketWrapperBase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class ReportTestTransportTest {
    private final SocketWrapperBase<?> socket = mock(SocketWrapperBase.class);
    private final ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
    private final List<Runnable> timers = new ArrayList<>();
    private final Runnable rejectUnread = mock(Runnable.class);
    private final ReportTestProtocol.Connection connection = new ReportTestProtocol.Connection(socket, scheduler, rejectUnread);
    private final ReportTestTransport guard = new ReportTestTransport(() -> connection);

    ReportTestTransportTest() {
        doAnswer(call -> {
            timers.add(call.getArgument(0));
            return mock(ScheduledFuture.class);
        }).when(scheduler).schedule(any(Runnable.class), anyLong(), eq(TimeUnit.MILLISECONDS));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/clans/1/reports", "/api/v1/clans/1/reports/2/start-review", "/api/v1/clans/1/reports/2/conclusion"})
    void byteCapsHaveInclusiveBoundaryAndCountUnknownLength(String path) throws Exception {
        var request = request("POST", path);
        int limit = ReportTestTransport.bodyLimit(request);
        byte[] exact = " ".repeat(limit).getBytes(StandardCharsets.UTF_8);
        request.setContent(exact);
        assertThat(run(request, (input, output) -> assertThat(input.getInputStream().readAllBytes()).isEqualTo(exact)).getStatus()).isEqualTo(200);
        request = request("POST", path);
        request.setContent(new byte[limit + 1]);
        assertThat(run(request, forbidden()).getStatus()).isEqualTo(413);
        var unknown = new MockHttpServletRequest("POST", path) {
            @Override
            public long getContentLengthLong() { return -1; }
        };
        unknown.setRemoteAddr("127.0.0.1");
        unknown.setContent(new byte[limit + 1]);
        assertThat(run(unknown, forbidden()).getStatus()).isEqualTo(413);
    }

    @ParameterizedTest
    @ValueSource(strings = {"gzip", "br", "deflate", "identity,gzip"})
    void compressedBodiesRejectedBeforeRead(String encoding) throws Exception {
        var request = request("POST", "/api/v1/clans/1/reports");
        request.addHeader("Content-Encoding", encoding);
        assertThat(run(request, forbidden()).getStatus()).isEqualTo(415);
        assertThat(timers).isEmpty();
    }

    @Test
    void duplicateEncodingAndNonUtf8CharsetRejected() throws Exception {
        var request = request("POST", "/api/v1/clans/1/reports");
        request.addHeader("Content-Encoding", "identity");
        request.addHeader("Content-Encoding", "identity");
        assertThat(run(request, forbidden()).getStatus()).isEqualTo(415);
        request = request("POST", "/api/v1/clans/1/reports");
        request.setContentType("application/json;charset=ISO-8859-1");
        assertThat(run(request, forbidden()).getStatus()).isEqualTo(415);
    }

    @Test
    void malformedUtf8CannotReachDomainAndMultibyteIsMeasuredInBytes() throws Exception {
        var request = request("POST", "/api/v1/clans/1/reports");
        request.setContent(new byte[]{(byte) 0xc3, (byte) 0x28});
        assertThat(run(request, forbidden()).getStatus()).isEqualTo(400);
        request = request("POST", "/api/v1/clans/1/reports");
        request.setContent("\u1ebf".repeat(11000).getBytes(StandardCharsets.UTF_8));
        assertThat(run(request, forbidden()).getStatus()).isEqualTo(413);
    }

    @Test
    void getBodyRejectedAndUnrelatedRoutesBypassGuard() throws Exception {
        var request = request("GET", "/api/v1/reports/me");
        request.setContent(new byte[]{1});
        assertThat(run(request, forbidden()).getStatus()).isEqualTo(400);
        assertThat(run(request("GET", "/api/v1/health"), (input, output) -> output.getWriter().write("OK")).getContentAsString()).isEqualTo("OK");
    }

    @Test
    void unownedRuntimeAndRemotePeerAreFailClosed() throws Exception {
        var response = new MockHttpServletResponse();
        new ReportTestTransport(() -> null).envelope().doFilter(request("GET", "/api/v1/reports/me"), response, forbidden());
        assertThat(response.getStatus()).isEqualTo(503);
        var request = request("GET", "/api/v1/reports/me");
        request.setRemoteAddr("192.0.2.1");
        assertThat(run(request, forbidden()).getStatus()).isEqualTo(503);
    }

    @Test
    void uriQueryAndRepeatedHeaderBoundaries() {
        var request = request("GET", "/" + "a".repeat(4095));
        assertThat(ReportTestTransport.envelopeStatus(request)).isZero();
        request.setRequestURI(request.getRequestURI() + "a");
        assertThat(ReportTestTransport.envelopeStatus(request)).isEqualTo(414);
        request = request("GET", "/api/v1/reports/me");
        request.setQueryString("a".repeat(2048));
        assertThat(ReportTestTransport.envelopeStatus(request)).isZero();
        request.setQueryString("a".repeat(2049));
        assertThat(ReportTestTransport.envelopeStatus(request)).isEqualTo(414);
        request = request("GET", "/api/v1/reports/me");
        request.addHeader("X", "a".repeat(8187));
        assertThat(ReportTestTransport.envelopeStatus(request)).isZero();
        request.addHeader("X", "a".repeat(8188));
        assertThat(ReportTestTransport.envelopeStatus(request)).isEqualTo(431);
        request = request("GET", "/api/v1/reports/me");
        for (int i = 0; i < 64; i++) { request.addHeader("X", "a"); }
        assertThat(ReportTestTransport.envelopeStatus(request)).isZero();
        request.addHeader("X", "a");
        assertThat(ReportTestTransport.envelopeStatus(request)).isEqualTo(431);
    }

    @Test
    void responseCapIsExactAndFlushCannotCommitEarly() throws Exception {
        var response = run(request("GET", "/api/v1/reports/me"), (input, output) -> {
            output.getOutputStream().write(new byte[ReportTestTransport.RESPONSE_LIMIT]);
            output.flushBuffer();
            assertThat(output.isCommitted()).isFalse();
        });
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).hasSize(ReportTestTransport.RESPONSE_LIMIT);
        response = run(request("GET", "/api/v1/reports/me"), (input, output) -> {
            output.getOutputStream().write(new byte[ReportTestTransport.RESPONSE_LIMIT]);
            output.flushBuffer();
            output.getOutputStream().write(1);
        });
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsString()).contains("REPORT_TEST_TRANSPORT_REJECTED");
        assertThat(response.getContentAsByteArray().length).isLessThan(1024);
    }

    @Test
    void writerSwallowedIOExceptionOrResetCannotEraseOverflow() throws Exception {
        var response = run(request("GET", "/api/v1/reports/me"), (input, output) -> {
            output.getWriter().write("a".repeat(ReportTestTransport.RESPONSE_LIMIT + 1));
            output.getWriter().flush();
            output.resetBuffer();
            output.getWriter().write("fake success");
        });
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsString()).doesNotContain("fake success");
    }

    @Test
    void declaredOversizeResponseCannotReturnSuccess() throws Exception {
        assertThat(run(request("GET", "/api/v1/reports/me"), (input, output) ->
                output.setContentLengthLong(ReportTestTransport.RESPONSE_LIMIT + 1)).getStatus()).isEqualTo(500);
    }

    @Test
    void bodyTimerIsCancelledBeforeDomainAndCannotCloseReusedSocket() throws Exception {
        AtomicBoolean domain = new AtomicBoolean();
        run(request("GET", "/api/v1/reports/me"), (input, output) -> {
            timers.get(1).run();
            domain.set(true);
            verify(socket, never()).close();
        });
        timers.forEach(Runnable::run);
        assertThat(domain).isTrue();
        verify(socket, never()).close();
    }

    @Test
    void executionTimeoutClosesSocketButDoesNotInterruptDomain() throws Exception {
        AtomicBoolean completed = new AtomicBoolean();
        run(request("GET", "/api/v1/reports/me"), (input, output) -> {
            timers.get(0).run();
            completed.set(true);
        });
        verify(socket).close();
        assertThat(completed).isTrue();
    }

    @Test
    void responseWriterAndStreamAreExclusive() throws Exception {
        var response = new ReportTestTransport.Capture(new MockHttpServletResponse());
        response.getWriter();
        assertThatThrownBy(response::getOutputStream).isInstanceOf(IllegalStateException.class);
        var other = new ReportTestTransport.Capture(new MockHttpServletResponse());
        other.getOutputStream();
        assertThatThrownBy(other::getWriter).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void responseResetKeepsPrivacyAndReleasesWriterSelection() throws Exception {
        var response = run(request("GET", "/api/v1/reports/me"), (input, output) -> {
            output.getWriter().write("discarded");
            output.reset();
            output.getOutputStream().write("bounded".getBytes(StandardCharsets.UTF_8));
        });
        assertThat(response.getContentAsString()).isEqualTo("bounded");
        assertThat(response.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
    }

    @Test
    void sendErrorAfterWriterDoesNotLeakItsPartialBody() throws Exception {
        var response = run(request("GET", "/api/v1/reports/me"), (input, output) -> {
            output.getWriter().write("private partial output");
            ((HttpServletResponse) output).sendError(503);
        });
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString()).contains("REPORT_TEST_TRANSPORT_REJECTED").doesNotContain("private partial");
    }

    @Test
    void authenticationRejectionDoesNotDrainAnUnreadBody() throws Exception {
        var request = request("POST", "/api/v1/clans/1/reports");
        request.setContent("{}".getBytes(StandardCharsets.UTF_8));
        var response = new MockHttpServletResponse();
        guard.envelope().doFilter(request, response, (input, output) -> ((HttpServletResponse) output).setStatus(401));
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("Connection")).isEqualTo("close");
        verify(rejectUnread, atLeastOnce()).run();
    }

    private MockHttpServletResponse run(MockHttpServletRequest request, FilterChain domain) throws Exception {
        var response = new MockHttpServletResponse();
        guard.envelope().doFilter(request, response, (input, output) -> guard.body().doFilter(input, output, domain));
        assertThat(response.getHeader("Cache-Control")).isEqualTo(request.getRequestURI().contains("/reports") ? "no-store" : null);
        return response;
    }

    private static MockHttpServletRequest request(String method, String path) {
        var request = new MockHttpServletRequest(method, path);
        request.setRemoteAddr("127.0.0.1");
        return request;
    }

    private static FilterChain forbidden() {
        return (input, output) -> { throw new AssertionError("Rejected input reached domain"); };
    }
}
