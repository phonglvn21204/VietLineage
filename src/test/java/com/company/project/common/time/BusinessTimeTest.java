package com.company.project.common.time;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;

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

    @Test
    void eventAutoCloseDefaultsToEnabledAndAcceptsAnOverride() throws IOException {
        var sources = new YamlPropertySourceLoader().load("app", new ClassPathResource("application.yml"));
        var environment = new StandardEnvironment();
        var properties = environment.getPropertySources();
        properties.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        properties.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        sources.forEach(properties::addLast);
        String flag = "app.event-finance.auto-close-enabled";
        assertEquals("true", environment.getProperty(flag));
        properties.addFirst(new MapPropertySource(
                "override", Map.of("EVENT_FINANCE_AUTO_CLOSE_ENABLED", "false")));
        assertEquals("false", environment.getProperty(flag));
    }
}
