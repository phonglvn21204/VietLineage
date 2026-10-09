package com.company.project.module.auth.service;

import com.company.project.common.exception.TooManyRequestsException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * JVM-global, email-independent flood guard for verification resends.
 * Deliberately a separate quota from forgot-password: a storm in one flow
 * must never eat the other flow's budget. Same fixed-window mechanics,
 * own property.
 */
@Component
public class EmailVerificationRateLimiter {

    private final int maxPerMinute;

    private Clock clock = Clock.systemUTC();

    private long currentWindow = -1;
    private long count = 0;

    public EmailVerificationRateLimiter(
            @Value("${app.email-verification.global-per-minute:60}") int maxPerMinute) {
        this.maxPerMinute = maxPerMinute;
    }

    /**
     * Test hook: deterministic time without waiting for minute edges.
     */
    void setClock(Clock clock) {
        this.clock = clock;
    }

    public synchronized void check() {
        long window = clock.instant().getEpochSecond() / 60;
        if (window != currentWindow) {
            currentWindow = window;
            count = 0;
        }
        if (++count > maxPerMinute) {
            throw new TooManyRequestsException(
                    "Too many requests, please try again later");
        }
    }
}

