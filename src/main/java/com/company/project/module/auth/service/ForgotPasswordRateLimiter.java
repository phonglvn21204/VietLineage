package com.company.project.module.auth.service;

import com.company.project.common.exception.TooManyRequestsException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * JVM-global, email-independent flood guard for forgot-password: at most
 * {@code maxPerMinute} calls per rolling minute, whoever the address belongs
 * to. Because it never looks at any email, its 429 cannot leak registration
 * state (unlike the per-email cooldown/cap, which stay silent instead).
 * In-memory by design for the base phase; a shared store would be needed
 * only with multiple instances.
 */
@Component
public class ForgotPasswordRateLimiter {

    private final int maxPerMinute;

    private Clock clock = Clock.systemUTC();

    private long currentWindow = -1;
    private long count = 0;

    public ForgotPasswordRateLimiter(
            @Value("${app.password-reset.global-per-minute:60}") int maxPerMinute) {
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

