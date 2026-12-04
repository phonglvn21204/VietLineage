package com.company.project.module.auth.service;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Remembers queue admission failures so recovery endpoints answer uniformly
 * before looking up an address. Cleared by successful queue admission or
 * after the quiet window. Resend failures happen asynchronously and do not
 * affect this flag or roll back an accepted request.
 */
@Component
public class MailQueueOutageGuard {

    private static final long QUIET_MINUTES = 5;

    private final AtomicReference<Instant> downUntil = new AtomicReference<>();

    public boolean isDown() {
        Instant until = downUntil.get();
        return until != null && Instant.now().isBefore(until);
    }

    public void markDown() {
        downUntil.set(Instant.now().plusSeconds(QUIET_MINUTES * 60L));
    }

    public void markUp() {
        downUntil.set(null);
    }
}

