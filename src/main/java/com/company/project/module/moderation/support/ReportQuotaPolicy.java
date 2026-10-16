package com.company.project.module.moderation.support;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Runtime attestation is supplied only by an owned synthetic test harness. */
public interface ReportQuotaPolicy {
    Optional<Scope> scope();

    record Scope(UUID epoch, UUID instanceId, String fingerprint, Instant coverageStartedAt, Instant minimumObservedAt) {
        public Scope {
            Objects.requireNonNull(epoch);
            Objects.requireNonNull(instanceId);
            Objects.requireNonNull(coverageStartedAt);
            Objects.requireNonNull(minimumObservedAt);
            if (fingerprint == null || !fingerprint.matches("[a-f0-9]{64}") || minimumObservedAt.isBefore(coverageStartedAt)) {
                throw new IllegalArgumentException("Invalid Report quota attestation");
            }
        }
    }
}
