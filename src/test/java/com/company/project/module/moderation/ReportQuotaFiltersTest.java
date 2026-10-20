package com.company.project.module.moderation;

import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.support.ReportQuotaAdmission;
import com.company.project.module.moderation.support.ReportQuotaPolicy;
import com.company.project.module.moderation.support.ReportQuotaRequestFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReportQuotaFiltersTest {
    private ReportQuotaAdmission admission;
    private ReportQuotaAdmission.Ticket ticket;
    private ReportQuotaRequestFilter filter;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void filterFixture() {
        admission = mock(ReportQuotaAdmission.class);
        Instant at = Instant.parse("2026-10-15T00:00:00Z");
        ticket = new ReportQuotaAdmission.Ticket(UUID.randomUUID(), new ReportQuotaPolicy.Scope(UUID.randomUUID(), UUID.randomUUID(),
                "a".repeat(64), at, at), true);
        when(admission.active()).thenReturn(true);
        when(admission.begin(true, "127.0.0.1")).thenReturn(ticket);
        filter = new ReportQuotaRequestFilter(admission, new ObjectMapper().findAndRegisterModules());
        request = new MockHttpServletRequest("POST", "/api/v1/clans/1/reports");
        request.setRemoteAddr("127.0.0.1");
        response = new MockHttpServletResponse();
    }

    @Test
    void realCompletionNotAgeOrIntermediateResponseReleasesSlot() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        var worker = Executors.newSingleThreadExecutor();
        try {
            var work = worker.submit(() -> {
                filter.doFilter(request, response, (req, res) -> {
                    entered.countDown();
                    try {
                        assertThat(finish.await(10, TimeUnit.SECONDS)).isTrue();
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new ServletException(interrupted);
                    }
                });
                return null;
            });
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            verify(admission).enter(ticket);
            verify(admission, never()).complete(ticket);
            finish.countDown();
            work.get(10, TimeUnit.SECONDS);
            verify(admission).leave();
            verify(admission).complete(ticket);
        } finally {
            finish.countDown();
            worker.shutdownNow();
            assertThat(worker.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void downstreamFailureStillCompletesAfterWorkUnwinds() {
        assertThatThrownBy(() -> filter.doFilter(request, response, (req, res) -> {
            throw new ServletException("Synthetic request failure");
        })).isInstanceOf(ServletException.class);
        verify(admission).leave();
        verify(admission).complete(ticket);
    }

    @Test
    void failedAdmissionDoesNotReadBodyOrEnterDomain() throws Exception {
        when(admission.begin(true, "127.0.0.1")).thenThrow(ReportException.quotaExceeded());
        request.setContent("{invalid".getBytes());
        filter.doFilter(request, response, (req, res) -> {
            throw new AssertionError("Rejected request reached domain");
        });
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(new ObjectMapper().readTree(response.getContentAsByteArray()).path("errorCode").asText()).isEqualTo("REPORT_QUOTA_EXCEEDED");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        verify(admission, never()).enter(ticket);
        verify(admission, never()).complete(ticket);
    }

    @Test
    void asynchronousWorkIsNotReclaimedWhenInitialDispatchReturns() throws Exception {
        request.setAsyncSupported(true);
        filter.doFilter(request, response, (req, res) -> request.startAsync());
        verify(admission).leave();
        verify(admission, never()).complete(ticket);
    }

    @Test
    void releaseAvailabilityFailureRetainsSlotWithoutOverwritingCompletedResponse() throws Exception {
        doThrow(ReportException.storeUnavailable()).when(admission).complete(ticket);
        filter.doFilter(request, response, (req, res) -> response.setStatus(201));
        assertThat(response.getStatus()).isEqualTo(201);
        verify(admission).complete(ticket);
    }

    @Test
    void defaultRuntimeDoesNotActivateAndUnrelatedRoutesDoNotConsumeReportQuota() throws Exception {
        when(admission.active()).thenReturn(false);
        filter.doFilter(request, response, (req, res) -> response.setStatus(204));
        assertThat(response.getStatus()).isEqualTo(204);
        verify(admission, never()).begin(true, "127.0.0.1");
        when(admission.active()).thenReturn(true);
        filter.doFilter(new MockHttpServletRequest("POST", "/api/v1/clans/1/events"), response, (req, res) -> { });
        verify(admission, never()).begin(true, "127.0.0.1");
    }
}
