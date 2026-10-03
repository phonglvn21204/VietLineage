package com.company.project.module.auth.service;

import com.company.project.common.exception.TooManyRequestsException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Deterministic unit test for the email-independent global limiter using a
 * manually advanced clock (no waiting for minute edges).
 */
class ForgotPasswordRateLimiterTest {

    /** Controllable clock for fully deterministic window tests. */
    static class ManualClock extends Clock {
        private Instant now;

        ManualClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void limitEnforcedWithinWindow_regardlessOfAddress() {
        ForgotPasswordRateLimiter limiter = new ForgotPasswordRateLimiter(3);
        ManualClock clock = new ManualClock(Instant.parse("2026-01-01T00:00:00Z"));
        limiter.setClock(clock);

        limiter.check();
        limiter.check();
        limiter.check();
        assertThatThrownBy(limiter::check)
                .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void windowReset_allowsNewBurst() {
        ForgotPasswordRateLimiter limiter = new ForgotPasswordRateLimiter(1);
        ManualClock clock = new ManualClock(Instant.parse("2026-01-01T00:00:00Z"));
        limiter.setClock(clock);

        limiter.check();
        assertThatThrownBy(limiter::check)
                .isInstanceOf(TooManyRequestsException.class);

        clock.advance(Duration.ofMinutes(2));
        limiter.check();
    }
}

