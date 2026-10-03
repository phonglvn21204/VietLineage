package com.company.project.module.geocoding.service;

import com.company.project.common.exception.BusinessException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Simple per-JVM abuse guard (NOT a distributed quota or billing guarantee).
 * Counts authenticated callers, never a caller-controlled userId. For multi-node
 * deployment replace with a shared limiter and Goong account-level quota alerts.
 */
@Component
public class GoongRateLimiter {
    private static final long WINDOW_MS = 60_000L;
    private final int perUserLimit;
    private final int globalLimit;
    private final Map<Long, Deque<Long>> userCalls = new HashMap<>();
    private final Deque<Long> globalCalls = new ArrayDeque<>();

    public GoongRateLimiter(
            @Value("${GOONG_PROXY_PER_USER_PER_MINUTE:20}") int perUserLimit,
            @Value("${GOONG_PROXY_GLOBAL_PER_MINUTE:100}") int globalLimit) {
        this.perUserLimit = Math.max(1, perUserLimit);
        this.globalLimit = Math.max(1, globalLimit);
    }

    public synchronized void acquire(Long authenticatedUserId) {
        if (authenticatedUserId == null) {
            throw new BusinessException("UNAUTHENTICATED", "Authentication required", HttpStatus.UNAUTHORIZED);
        }
        long now = System.currentTimeMillis();
        expire(globalCalls, now);
        for (Iterator<Map.Entry<Long, Deque<Long>>> it = userCalls.entrySet().iterator(); it.hasNext();) {
            Map.Entry<Long, Deque<Long>> entry = it.next();
            expire(entry.getValue(), now);
            if (entry.getValue().isEmpty()) {
                it.remove();
            }
        }
        Deque<Long> calls = userCalls.computeIfAbsent(authenticatedUserId, k -> new ArrayDeque<>());
        if (calls.size() >= perUserLimit || globalCalls.size() >= globalLimit) {
            throw new BusinessException("GOONG_RATE_LIMIT", "Map lookup rate limit exceeded", HttpStatus.TOO_MANY_REQUESTS);
        }
        calls.addLast(now);
        globalCalls.addLast(now);
    }

    private static void expire(Deque<Long> calls, long now) {
        while (!calls.isEmpty() && now - calls.peekFirst() >= WINDOW_MS) {
            calls.removeFirst();
        }
    }
}

