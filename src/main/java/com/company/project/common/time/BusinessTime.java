package com.company.project.common.time;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * Separate absolute audit time from Vietnam business wall-clock time.
 * Do not use the default JVM timezone to calculate payment or event deadlines.
 */
public final class BusinessTime {
    public static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private BusinessTime() {
    }

    public static LocalDateTime nowUtc() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    public static LocalDateTime nowVietnam() {
        return vietnam(Instant.now());
    }

    public static LocalDateTime vietnam(Instant instant) {
        return LocalDateTime.ofInstant(instant, VIETNAM_ZONE);
    }
}
