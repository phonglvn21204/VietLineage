package com.company.project.module.moderation;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class ReportRecoveryQuarantineTest {
    private static final Set<String> COVERAGE = Set.of("DATA", "ATTEMPTS", "PRIVACY", "KEYS", "FENCE");

    @Test
    void absentHintRemainsClosed() {
        assertEquals(Set.of(ReportRecoveryQuarantine.Gap.MISSING_HINT, ReportRecoveryQuarantine.Gap.RELEASE_NOT_IMPLEMENTED),
                gate(null).gaps());
    }

    @Test
    void wrongScopeAndStaleIncompleteHintAreSeparateGaps() {
        assertEquals(Set.of(ReportRecoveryQuarantine.Gap.SCOPE_MISMATCH, ReportRecoveryQuarantine.Gap.STALE_HINT,
                        ReportRecoveryQuarantine.Gap.INCOMPLETE_HINT, ReportRecoveryQuarantine.Gap.RELEASE_NOT_IMPLEMENTED),
                gate(new ReportRecoveryQuarantine.Hint("another", 1, Set.of("DATA"))).gaps());
    }

    @Test
    void apparentlyCompleteHintCannotAuthorizeRelease() {
        assertEquals(Set.of(ReportRecoveryQuarantine.Gap.RELEASE_NOT_IMPLEMENTED),
                gate(new ReportRecoveryQuarantine.Hint("synthetic", 2, COVERAGE)).gaps());
    }

    @ParameterizedTest
    @ValueSource(strings = {"DATA", "ATTEMPTS", "PRIVACY", "KEYS", "FENCE"})
    void eachMissingCoverageIsRejected(String item) {
        Set<String> partial = new HashSet<>(COVERAGE);
        partial.remove(item);
        assertTrue(gate(new ReportRecoveryQuarantine.Hint("synthetic", 2, partial)).gaps()
                .contains(ReportRecoveryQuarantine.Gap.INCOMPLETE_HINT));
    }

    @Test
    void hintsAndAssessmentCannotBeMutatedIntoApproval() {
        Set<String> partial = new HashSet<>(Set.of("DATA"));
        var hint = new ReportRecoveryQuarantine.Hint("synthetic", 2, partial);
        partial.addAll(COVERAGE);
        var quarantine = gate(hint);
        assertTrue(quarantine.gaps().contains(ReportRecoveryQuarantine.Gap.INCOMPLETE_HINT));
        assertThrows(UnsupportedOperationException.class, () -> quarantine.gaps().clear());
    }

    @Test
    void malformedExpectationsDoNotBecomeAnInactiveGate() {
        assertThrows(IllegalArgumentException.class, () -> new ReportRecoveryQuarantine(null, 2, null));
        assertThrows(IllegalArgumentException.class, () -> new ReportRecoveryQuarantine(" ", 2, null));
        assertThrows(IllegalArgumentException.class, () -> new ReportRecoveryQuarantine("synthetic", 0, null));
        assertTrue(gate(new ReportRecoveryQuarantine.Hint(null, -1, null)).gaps().size() > 1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/reports/me", "/api/v1/reports/me/1", "/api/v1/clans/1/reports",
            "/api/v1/clans/1/reports/1/history", "/api/v1/clans/1/reports/1/start-review", "/api/v1/users/me",
            "/api/v1/auth/login", "/api/v1/health", "/not-a-report-route"})
    void wholeRestoredBackendIsClosedBeforeDownstreamFilters(String path) throws Exception {
        var request = new MockHttpServletRequest("POST", path);
        request.addHeader("X-Recovery-Approved", "true");
        request.addHeader("Authorization", "Bearer invalid");
        var response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);
        gate(null).ingress().doFilter(request, response, chain);
        verifyNoInteractions(chain);
        assertEquals(503, response.getStatus());
        assertEquals("no-store", response.getHeader("Cache-Control"));
        assertEquals("no-referrer", response.getHeader("Referrer-Policy"));
        assertEquals(ReportRecoveryQuarantine.ERROR, response.getContentAsString());
        assertFalse(response.getContentAsString().contains("data"));
    }

    @ParameterizedTest
    @EnumSource(DispatcherType.class)
    void redispatchDoesNotBypassQuarantine(DispatcherType dispatch) throws Exception {
        var request = new MockHttpServletRequest();
        request.setDispatcherType(dispatch);
        FilterChain chain = mock(FilterChain.class);
        gate(null).ingress().doFilter(request, new MockHttpServletResponse(), chain);
        verifyNoInteractions(chain);
    }

    @Test
    void workerAndRecreatedGateRemainClosedEvenWithCompleteHints() {
        Runnable worker = mock(Runnable.class);
        for (int restart = 0; restart < 2; restart++) {
            var quarantine = gate(new ReportRecoveryQuarantine.Hint("synthetic", Long.MAX_VALUE, COVERAGE));
            assertThrows(ReportRecoveryQuarantine.Quarantined.class, () -> quarantine.runWorker(worker));
        }
        verifyNoInteractions(worker);
    }

    private ReportRecoveryQuarantine gate(ReportRecoveryQuarantine.Hint hint) {
        return new ReportRecoveryQuarantine("synthetic", 2, hint);
    }
}
