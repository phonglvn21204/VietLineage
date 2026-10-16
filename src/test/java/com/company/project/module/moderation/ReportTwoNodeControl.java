package com.company.project.module.moderation;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static com.company.project.module.moderation.ReportHttpRuntime.require;

/** Server-side test coordination only, never selected by an HTTP header or endpoint. */
final class ReportTwoNodeControl {
    private volatile Plan plan;
    private final AtomicLong rollbackActor = new AtomicLong();

    synchronized Plan arm(String mode, Set<Long> actors, int count) {
        require(plan == null || plan.finished.getCount() == 0, "Previous two-node plan still active");
        plan = new Plan(mode, actors, count);
        return plan;
    }

    Plan current() {
        require(plan != null, "Two-node plan missing");
        return plan;
    }

    void failAfterCharge(long actor) {
        require(actor > 0 && rollbackActor.compareAndSet(0, actor), "Rollback probe already armed");
    }

    boolean rollback(long actor) {
        return actor > 0 && rollbackActor.compareAndSet(actor, 0);
    }

    Filter filter() {
        return (request, response, chain) -> {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            Plan active = plan;
            boolean claimed = ReportTestTransport.report((HttpServletRequest) request) && active != null
                    && auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof Long actor && active.claim(actor);
            if (!claimed) {
                chain.doFilter(request, response);
                return;
            }
            active.entered.countDown();
            try {
                if ("HOLD".equals(active.mode)) {
                    try {
                        require(active.release.await(8, TimeUnit.SECONDS), "Two-node request gate deadline");
                    } catch (InterruptedException failure) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Two-node request gate interrupted", failure);
                    }
                }
                chain.doFilter(request, response);
                if ("OVERFLOW".equals(active.mode)) {
                    response.getOutputStream().write(new byte[ReportTestTransport.RESPONSE_LIMIT + 1]);
                }
            } finally {
                active.finished.countDown();
            }
        };
    }

    static final class Plan {
        final String mode;
        final CountDownLatch entered;
        final CountDownLatch release = new CountDownLatch(1);
        final CountDownLatch finished;
        private final Set<Long> actors;
        private final AtomicInteger remaining;

        Plan(String mode, Set<Long> actors, int count) {
            require(Set.of("HOLD", "OVERFLOW", "OBSERVE").contains(mode), "Unknown two-node probe");
            require(!actors.isEmpty() && actors.stream().allMatch(id -> id != null && id > 0)
                    && count > 0 && count <= 16, "Invalid two-node probe scope");
            this.mode = mode;
            this.actors = Set.copyOf(actors);
            entered = new CountDownLatch(count);
            finished = new CountDownLatch(count);
            remaining = new AtomicInteger(count);
        }

        boolean claim(long actor) {
            if (!actors.contains(actor)) {
                return false;
            }
            int before = remaining.get();
            while (before > 0) {
                if (remaining.compareAndSet(before, before - 1)) {
                    return true;
                }
                before = remaining.get();
            }
            return false;
        }
    }
}
