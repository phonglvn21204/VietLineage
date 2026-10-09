package com.company.project.module.auth.service;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Remembers a recent SMTP outage so forgot-password answers uniformly while
 * mail is down: without it, a known address would get 503 (send attempted
 * and failed) while an unknown one gets 200 — leaking registration exactly
 * when the system is most observable. While the flag holds, every address
 * gets the same 503 before any user lookup. Cleared by any successful send
 * or after the quiet window lapses.
 */
@Component
public class SmtpOutageGuard {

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

