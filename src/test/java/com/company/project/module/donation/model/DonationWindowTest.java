package com.company.project.module.donation.model;

import com.company.project.module.donation.exception.DonationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DonationWindowTest {
    private final LocalDateTime opens = LocalDateTime.of(2026, 11, 1, 9, 0);
    private final LocalDateTime closes = opens.plusDays(1);

    @Test
    void rangeIncludesOpenAndExcludesCloseAtSubsecondBoundary() {
        var window = new DonationWindow(opens, closes);
        assertThat(window.contains(opens.minusNanos(1))).isFalse();
        assertThat(window.contains(opens)).isTrue();
        assertThat(window.contains(closes.minusNanos(1))).isTrue();
        assertThat(window.contains(closes)).isFalse();
        assertThat(window.contains(closes.plusNanos(1))).isFalse();
    }

    @Test
    void optionalCloseMeansNoAutomaticTimeoutOrTargetCap() {
        var window = new DonationWindow(opens, null);
        assertThat(window.contains(opens)).isTrue();
        assertThat(window.contains(opens.plusYears(100))).isTrue();
        assertThat(window.contains(opens.minusSeconds(1))).isFalse();
    }

    @Test
    void onlyAnExplicitOpenTimeCreatesAReceivingWindow() {
        assertThrows(DonationException.class, () -> new DonationWindow(null, null));
        assertThrows(DonationException.class, () -> new DonationWindow(null, closes));
        assertThrows(DonationException.class, () -> new DonationWindow(opens, opens));
        assertThrows(DonationException.class, () -> new DonationWindow(opens, opens.minusSeconds(1)));
        assertThrows(DonationException.class, () -> new DonationWindow(opens, closes).contains(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0000-01-01T00:00:00", "+10000-01-01T00:00:00", "2026-11-01T09:00:00.001"})
    void rejectsInvalidDatePrecisionOrYear(String value) {
        var date = LocalDateTime.parse(value);
        assertThrows(DonationException.class, () -> new DonationWindow(date, null));
        assertThrows(DonationException.class, () -> new DonationWindow(opens, date));
    }

    @Test
    void businessZoneIsExplicitAndNotJvmDefault() {
        var local = LocalDateTime.ofInstant(Instant.parse("2026-11-01T02:00:00Z"), DonationWindow.BUSINESS_ZONE);
        assertThat(DonationWindow.BUSINESS_ZONE.getId()).isEqualTo("Asia/Ho_Chi_Minh");
        assertThat(local).isEqualTo(opens);
        assertThat(new DonationWindow(opens, closes).contains(local)).isTrue();
    }
}
