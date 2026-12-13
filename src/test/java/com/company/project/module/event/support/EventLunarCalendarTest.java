package com.company.project.module.event.support;

import com.company.project.module.event.support.calendar.VietnameseLunarCalendar;
import com.company.project.module.event.support.calendar.VietnameseLunarCalendar.LunarDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EventLunarCalendarTest {
    // Official Vietnamese government paired solar/lunar dates, URLs in event-02a report.
    @ParameterizedTest
    @CsvSource({"2024-02-10,2024,1,1", "2024-02-09,2023,12,30", "2024-02-01,2023,12,22",
            "2024-02-02,2023,12,23", "2025-01-25,2024,12,26", "2025-02-02,2025,1,5",
            "2022-08-28,2022,8,2"})
    void pairedFixtures(String solar, int year, int month, int day) {
        LunarDate lunar = new LunarDate(year, month, day, false);
        assertThat(VietnameseLunarCalendar.fromSolar(LocalDate.parse(solar))).isEqualTo(lunar);
        assertThat(VietnameseLunarCalendar.toSolar(lunar)).contains(LocalDate.parse(solar));
    }

    @Test
    void everyDayInSupportedModernRangeRoundTripsIncludingLeapMonths() {
        int leapDays = 0;
        for (LocalDate day = LocalDate.of(1901, 1, 1); day.isBefore(LocalDate.of(2099, 1, 1)); day = day.plusDays(1)) {
            LunarDate lunar = VietnameseLunarCalendar.fromSolar(day);
            assertThat(VietnameseLunarCalendar.toSolar(lunar)).as("round trip %s", day).contains(day);
            if (lunar.leapMonth()) {
                leapDays++;
            }
        }
        assertThat(leapDays).isGreaterThan(1500);
    }

    @Test
    void rejectsInvalidLeapMonthAndOverflowInsteadOfRollingIntoNextMonth() {
        assertThat(VietnameseLunarCalendar.toSolar(new LunarDate(2024, 1, 1, true))).isEmpty();
        assertThat(VietnameseLunarCalendar.toSolar(new LunarDate(2023, 1, 1, true))).isEmpty();
        assertThat(VietnameseLunarCalendar.toSolar(new LunarDate(2024, 1, 31, false))).isEmpty();
        for (int month = 1; month <= 12; month++) {
            if (VietnameseLunarCalendar.toSolar(new LunarDate(2024, month, 30, false)).isEmpty()) {
                assertThat(VietnameseLunarCalendar.toSolar(new LunarDate(2024, month, 29, false))).isPresent();
            }
        }
    }

    @Test
    void supportedRangeIsExplicit() {
        assertThatThrownBy(() -> VietnameseLunarCalendar.fromSolar(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VietnameseLunarCalendar.fromSolar(LocalDate.of(1899, 12, 31)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VietnameseLunarCalendar.fromSolar(LocalDate.of(2100, 1, 1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(VietnameseLunarCalendar.toSolar(null)).isEmpty();
        assertThat(VietnameseLunarCalendar.toSolar(new LunarDate(1899, 1, 1, false))).isEmpty();
        assertThat(VietnameseLunarCalendar.toSolar(new LunarDate(2100, 1, 1, false))).isEmpty();
        assertThat(VietnameseLunarCalendar.toSolar(new LunarDate(2026, 0, 1, false))).isEmpty();
        assertThat(VietnameseLunarCalendar.toSolar(new LunarDate(2026, 13, 1, false))).isEmpty();
        assertThat(VietnameseLunarCalendar.toSolar(new LunarDate(2026, 1, 0, false))).isEmpty();
        assertThat(VietnameseLunarCalendar.toSolar(new LunarDate(2026, 1, 31, false))).isEmpty();
    }
}
