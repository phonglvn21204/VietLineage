package com.company.project.module.auth.service;

import com.company.project.common.exception.TooManyRequestsException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;

/**
 * JVM-global, phone-independent flood guard for phone-OTP send requests.
 * At most {@code maxPerMinute} calls per rolling minute, regardless of which
 * phone or user is targeted. Provides a global backstop against bulk SMS abuse
 * without leaking per-user information (the per-user cooldown and cap are
 * enforced separately in the DB via {@code PhoneVerificationRequest}).
 *
 * <p>Deliberately a separate quota from the email flows: a burst in one flow
 * must not exhaust another flow's budget.
 *
 * <p>In-memory (fixed-window) by design: consistent with
 * {@link ForgotPasswordRateLimiter} and {@link EmailVerificationRateLimiter}.
 * For multi-instance deployments a shared store would be needed (backlog).
 */
@Component
public class PhoneVerificationRateLimiter {

    private final int maxPerMinute;

    private Clock clock = Clock.systemUTC();

    private long currentWindow = -1;
    private long count = 0;

    public PhoneVerificationRateLimiter(
            @Value("${app.phone-verification.global-per-minute:30}") int maxPerMinute) {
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

