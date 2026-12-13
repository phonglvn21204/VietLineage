package com.company.project.module.event.support;

import com.company.project.module.event.support.calendar.VietnameseLunarCalendar;
import com.company.project.module.event.support.calendar.VietnameseLunarCalendar.LunarDate;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.AnniversaryDay30Policy;
import com.company.project.module.familytree.enums.AnniversaryLeapPolicy;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EventAnniversaryCalculatorTest {
    private GenealogyDate lunar(int month, int day, Boolean leap) {
        return GenealogyDate.builder().calendar(GenealogyCalendar.LUNAR).precision(DatePrecision.DAY)
                .qualifier(DateQualifier.EXACT).month(month).day(day).leapMonth(leap).build();
    }

    @ParameterizedTest
    @EnumSource(AnniversaryLeapPolicy.class)
    void explicitLeapPolicy(AnniversaryLeapPolicy policy) {
        var result = AnniversaryCalculator.calculate(lunar(2, 1, true), 2023, policy, AnniversaryDay30Policy.EXACT_ONLY);
        int expected = switch (policy) {
            case UNSPECIFIED -> 0;
            case LEAP_ONLY, REGULAR_MONTH -> 1;
            case BOTH -> 2;
        };
        assertThat(result.occurrences()).hasSize(expected);
        if (policy == AnniversaryLeapPolicy.BOTH) {
            assertThat(result.occurrences()).extracting(o -> o.leapMonth()).containsExactly(false, true);
        }
    }

    @ParameterizedTest
    @EnumSource(AnniversaryDay30Policy.class)
    void day30PolicyNeverGuesses(AnniversaryDay30Policy policy) {
        int shortMonth = 1;
        while (VietnameseLunarCalendar.toSolar(new LunarDate(2024, shortMonth, 30, false)).isPresent()) {
            shortMonth++;
        }
        var result = AnniversaryCalculator.calculate(lunar(shortMonth, 30, false), 2024,
                AnniversaryLeapPolicy.UNSPECIFIED, policy);
        assertThat(result.occurrences()).hasSize(policy == AnniversaryDay30Policy.LAST_DAY ? 1 : 0);
        if (policy == AnniversaryDay30Policy.LAST_DAY) {
            assertThat(result.occurrences().get(0).dayAdjusted()).isTrue();
        }
    }

    @Test
    void ordinaryMonthDoesNotDuplicateOnLeapYear() {
        assertThat(AnniversaryCalculator.calculate(lunar(2, 1, false), 2023,
                AnniversaryLeapPolicy.BOTH, AnniversaryDay30Policy.LAST_DAY).occurrences()).hasSize(1);
    }

    @Test
    void unknownOrApproximateSourcesAreNotScheduled() {
        assertThat(AnniversaryCalculator.calculate(null, 2026, null, null).reason()).isEqualTo("EXACT_ANNIVERSARY_REQUIRED");
        GenealogyDate source = lunar(1, 1, null);
        assertThat(AnniversaryCalculator.calculate(source, 2026, null, null).reason()).isEqualTo("LUNAR_MONTH_KIND_REQUIRED");
        source.setQualifier(DateQualifier.APPROXIMATE);
        assertThat(AnniversaryCalculator.calculate(source, 2026, null, null).occurrences()).isEmpty();
    }

    @Test
    void solarLeapDayAndSourceYearAreNotInvented() {
        GenealogyDate source = GenealogyDate.exact(LocalDate.of(2024, 2, 29));
        source.setYear(null);
        assertThat(AnniversaryCalculator.calculate(source, 2025, null, null).reason()).isEqualTo("SOLAR_DATE_ABSENT");
        assertThat(AnniversaryCalculator.calculate(source, 2023, null, null).reason()).isEqualTo("SOLAR_DATE_ABSENT");
        assertThat(AnniversaryCalculator.calculate(source, 2028, null, null).occurrences().get(0).solarDate())
                .isEqualTo(LocalDate.of(2028, 2, 29));
    }

    @Test
    void legacyYearBearingAnniversaryIsNotScheduledAgainstProfilePolicy() {
        var source = lunar(1, 1, true);
        source.setYear(2024);
        assertThat(AnniversaryCalculator.calculate(source, 2026, AnniversaryLeapPolicy.REGULAR_MONTH,
                AnniversaryDay30Policy.LAST_DAY).reason()).isEqualTo("RECURRING_DATE_REQUIRED");
    }

    @Test
    void yearAndExactSourceShapeAreRequiredBeforeCalendarConversion() {
        assertThatThrownBy(() -> AnniversaryCalculator.calculate(lunar(1, 1, false), 1899, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AnniversaryCalculator.calculate(lunar(1, 1, false), 2099, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        GenealogyDate source = lunar(1, 1, false);
        source.setPrecision(DatePrecision.MONTH);
        assertThat(AnniversaryCalculator.calculate(source, 2026, null, null).reason())
                .isEqualTo("EXACT_ANNIVERSARY_REQUIRED");
        source = lunar(1, 1, false);
        source.setMonth(null);
        assertThat(AnniversaryCalculator.calculate(source, 2026, null, null).reason())
                .isEqualTo("EXACT_ANNIVERSARY_REQUIRED");
        source = lunar(1, 1, false);
        source.setDay(null);
        assertThat(AnniversaryCalculator.calculate(source, 2026, null, null).reason())
                .isEqualTo("EXACT_ANNIVERSARY_REQUIRED");
    }

    @Test
    void leapAndShortMonthPoliciesMustBeExplicitWhenNeeded() {
        assertThat(AnniversaryCalculator.calculate(lunar(2, 1, true), 2023, null,
                AnniversaryDay30Policy.EXACT_ONLY).reason()).isEqualTo("LEAP_POLICY_REQUIRED");
        int shortMonth = 1;
        while (VietnameseLunarCalendar.toSolar(new LunarDate(2024, shortMonth, 30, false)).isPresent()) {
            shortMonth++;
        }
        assertThat(AnniversaryCalculator.calculate(lunar(shortMonth, 30, false), 2024,
                AnniversaryLeapPolicy.UNSPECIFIED, null).reason()).isEqualTo("DAY30_POLICY_REQUIRED");
    }
}
