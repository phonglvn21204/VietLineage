package com.company.project.module.moderation;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** Negative-only TEST prototype. Hints are not authenticated proof; there is no release operation. */
final class ReportRecoveryQuarantine {
    static final String ERROR = "{\"status\":503,\"message\":\"Restore quarantine\"}";
    private final Set<Gap> gaps;

    ReportRecoveryQuarantine(String expectedScope, long minimumRevision, Hint hint) {
        if (expectedScope == null || expectedScope.isBlank() || minimumRevision < 1) {
            throw new IllegalArgumentException("Synthetic recovery expectation required");
        }
        EnumSet<Gap> missing = EnumSet.of(Gap.RELEASE_NOT_IMPLEMENTED);
        if (hint == null) {
            missing.add(Gap.MISSING_HINT);
        } else {
            if (!expectedScope.equals(hint.scope())) {
                missing.add(Gap.SCOPE_MISMATCH);
            }
            if (hint.revision() < minimumRevision) {
                missing.add(Gap.STALE_HINT);
            }
            if (!hint.coverage().containsAll(Set.of("DATA", "ATTEMPTS", "PRIVACY", "KEYS", "FENCE"))) {
                missing.add(Gap.INCOMPLETE_HINT);
            }
        }
        gaps = Collections.unmodifiableSet(missing);
    }

    Set<Gap> gaps() {
        return gaps;
    }

    Filter ingress() {
        return (request, response, chain) -> {
            HttpServletResponse http = (HttpServletResponse) response;
            http.setStatus(503);
            http.setHeader("Cache-Control", "no-store");
            http.setHeader("Referrer-Policy", "no-referrer");
            http.setContentType("application/json");
            http.setCharacterEncoding(StandardCharsets.UTF_8.name());
            http.getWriter().write(ERROR);
        };
    }

    void runWorker(Runnable work) {
        // Deliberately no positive path: operational proof/authority is not approved.
        throw new Quarantined();
    }

    enum Gap {
        RELEASE_NOT_IMPLEMENTED, MISSING_HINT, SCOPE_MISMATCH, STALE_HINT, INCOMPLETE_HINT
    }

    record Hint(String scope, long revision, Set<String> coverage) {
        Hint {
            coverage = coverage == null ? Set.of() : Set.copyOf(coverage);
        }
    }

    static final class Quarantined extends IllegalStateException {
        Quarantined() {
            super("Restore quarantine");
        }
    }
}
