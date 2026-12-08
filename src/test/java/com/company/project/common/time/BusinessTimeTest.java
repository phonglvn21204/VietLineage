package com.company.project.common.time;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class BusinessTimeTest {
    @Test
    void convertsAbsoluteTimeToVietnamIncludingDateRollover() {
        assertEquals(LocalDateTime.parse("2026-12-08T12:30:00"),
                BusinessTime.vietnam(Instant.parse("2026-12-08T05:30:00Z")));
        assertEquals(LocalDateTime.parse("2027-01-01T03:00:00"),
                BusinessTime.vietnam(Instant.parse("2026-12-31T20:00:00Z")));
    }

    @Test
    void auditClockIsUtcRegardlessOfJvmZone() {
        Instant before = Instant.now();
        Instant audit = BusinessTime.nowUtc().toInstant(ZoneOffset.UTC);
        Instant after = Instant.now();
        assertFalse(audit.isBefore(before));
        assertFalse(audit.isAfter(after));
    }
}
