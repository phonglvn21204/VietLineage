package com.company.project.module.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.event.support.calendar.VietnameseLunarCalendar;
import com.company.project.module.event.support.calendar.VietnameseLunarCalendar.LunarDate;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class VietnameseLunarCalendarDecisionBoundaryTest {
    @Test
    void fromSolarRejectsNullAndUnsupportedYearsAndAcceptsBoundaries() {
        assertThatThrownBy(() -> VietnameseLunarCalendar.fromSolar(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VietnameseLunarCalendar.fromSolar(LocalDate.of(1899, 12, 31)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VietnameseLunarCalendar.fromSolar(LocalDate.of(2100, 1, 1)))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(VietnameseLunarCalendar.fromSolar(LocalDate.of(1900, 1, 31))).isNotNull();
        assertThat(VietnameseLunarCalendar.fromSolar(LocalDate.of(2099, 12, 1))).isNotNull();
    }

    @Test
    void toSolarRejectsEveryInputBoundaryWithoutThrowing() {
        assertThat(VietnameseLunarCalendar.toSolar(null)).isEmpty();
        assertThat(VietnameseLunarCalendar.toSolar(new LunarDate(1899, 1, 1, false))).isEmpty();
        assertThat(VietnameseLunarCalendar.toSolar(new LunarDate(2100, 1, 1, false))).isEmpty();
        assertThat(VietnameseLunarCalendar.toSolar(new LunarDate(2026, 0, 1, false))).isEmpty();
        assertThat(VietnameseLunarCalendar.toSolar(new LunarDate(2026, 13, 1, false))).isEmpty();
        assertThat(VietnameseLunarCalendar.toSolar(new LunarDate(2026, 1, 0, false))).isEmpty();
        assertThat(VietnameseLunarCalendar.toSolar(new LunarDate(2026, 1, 31, false))).isEmpty();
    }

    @Test
    void solarLunarRoundTripPreservesValidDates() {
        for (LocalDate solar : new LocalDate[]{
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 17),
                LocalDate.of(2026, 9, 25), LocalDate.of(2026, 12, 31)}) {
            LunarDate lunar = VietnameseLunarCalendar.fromSolar(solar);
            assertThat(VietnameseLunarCalendar.toSolar(lunar)).contains(solar);
        }
    }

    @Test
    void impossibleLeapMonthReturnsEmpty() {
        boolean foundImpossible = false;
        for (int month = 1; month <= 12; month++) {
            var result = VietnameseLunarCalendar.toSolar(new LunarDate(2026, month, 1, true));
            if (result.isEmpty()) {
                foundImpossible = true;
                break;
            }
        }
        assertThat(foundImpossible).isTrue();
    }
}
