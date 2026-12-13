package com.company.project.module.event.support;

import com.company.project.module.event.enums.RecurrenceEndCondition;
import com.company.project.module.event.enums.RecurrencePattern;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.support.calendar.VietnameseLunarCalendar;
import com.company.project.module.event.support.calendar.VietnameseLunarCalendar.LunarDate;
import com.company.project.module.familytree.enums.AnniversaryDay30Policy;
import com.company.project.module.familytree.enums.AnniversaryLeapPolicy;
import java.time.LocalDate;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecurrenceScheduleBoundaryTest {
    private static final LocalDate START = LocalDate.of(2026, 1, 1);

    static Stream<Arguments> invalidSchedules() {
        return Stream.of(
                args("missing start", null, RecurrencePattern.WEEKLY, 1, RecurrenceEndCondition.NEVER, null, null, null, null),
                args("before supported year", LocalDate.of(1900, 12, 31), RecurrencePattern.WEEKLY, 1, RecurrenceEndCondition.NEVER, null, null, null, null),
                args("after supported date", LocalDate.of(2099, 1, 1), RecurrencePattern.WEEKLY, 1, RecurrenceEndCondition.NEVER, null, null, null, null),
                args("missing pattern", START, null, 1, RecurrenceEndCondition.NEVER, null, null, null, null),
                args("missing ending", START, RecurrencePattern.WEEKLY, 1, null, null, null, null, null),
                args("interval zero", START, RecurrencePattern.WEEKLY, 0, RecurrenceEndCondition.NEVER, null, null, null, null),
                args("interval 53", START, RecurrencePattern.WEEKLY, 53, RecurrenceEndCondition.NEVER, null, null, null, null),
                args("never with until", START, RecurrencePattern.MONTHLY, 1, RecurrenceEndCondition.NEVER, START, null, null, null),
                args("never with count", START, RecurrencePattern.MONTHLY, 1, RecurrenceEndCondition.NEVER, null, 1, null, null),
                args("until without date", START, RecurrencePattern.MONTHLY, 1, RecurrenceEndCondition.UNTIL_DATE, null, null, null, null),
                args("until before anchor", START, RecurrencePattern.MONTHLY, 1, RecurrenceEndCondition.UNTIL_DATE, START.minusDays(1), null, null, null),
                args("until beyond supported range", START, RecurrencePattern.MONTHLY, 1, RecurrenceEndCondition.UNTIL_DATE, LocalDate.of(2099, 1, 1), null, null, null),
                args("until with count", START, RecurrencePattern.MONTHLY, 1, RecurrenceEndCondition.UNTIL_DATE, START, 1, null, null),
                args("count with until", START, RecurrencePattern.MONTHLY, 1, RecurrenceEndCondition.AFTER_COUNT, START, 1, null, null),
                args("missing count", START, RecurrencePattern.MONTHLY, 1, RecurrenceEndCondition.AFTER_COUNT, null, null, null, null),
                args("zero count", START, RecurrencePattern.MONTHLY, 1, RecurrenceEndCondition.AFTER_COUNT, null, 0, null, null),
                args("count beyond batch limit", START, RecurrencePattern.MONTHLY, 1, RecurrenceEndCondition.AFTER_COUNT, null, 101, null, null),
                args("solar with leap policy", START, RecurrencePattern.YEARLY_SOLAR, 1, RecurrenceEndCondition.NEVER, null, null, AnniversaryLeapPolicy.REGULAR_MONTH, null),
                args("solar with day policy", START, RecurrencePattern.YEARLY_SOLAR, 1, RecurrenceEndCondition.NEVER, null, null, null, AnniversaryDay30Policy.LAST_DAY),
                args("lunar missing leap policy", START, RecurrencePattern.YEARLY_LUNAR, 1, RecurrenceEndCondition.NEVER, null, null, null, AnniversaryDay30Policy.LAST_DAY),
                args("lunar unspecified leap policy", START, RecurrencePattern.YEARLY_LUNAR, 1, RecurrenceEndCondition.NEVER, null, null, AnniversaryLeapPolicy.UNSPECIFIED, AnniversaryDay30Policy.LAST_DAY),
                args("lunar missing day policy", START, RecurrencePattern.YEARLY_LUNAR, 1, RecurrenceEndCondition.NEVER, null, null, AnniversaryLeapPolicy.BOTH, null),
                args("lunar unspecified day policy", START, RecurrencePattern.YEARLY_LUNAR, 1, RecurrenceEndCondition.NEVER, null, null, AnniversaryLeapPolicy.BOTH, AnniversaryDay30Policy.UNSPECIFIED));
    }

    private static Arguments args(String name, LocalDate start, RecurrencePattern pattern, int interval,
            RecurrenceEndCondition end, LocalDate until, Integer count,
            AnniversaryLeapPolicy leap, AnniversaryDay30Policy day) {
        return Arguments.of(name, start, pattern, interval, end, until, count, leap, day);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidSchedules")
    void refusesContradictoryOrUnboundedScheduleDefinitions(String name, LocalDate start,
            RecurrencePattern pattern, int interval, RecurrenceEndCondition end, LocalDate until,
            Integer count, AnniversaryLeapPolicy leap, AnniversaryDay30Policy day) {
        assertThatThrownBy(() -> new RecurrenceSchedule(start, pattern, interval, end, until, count, leap, day))
                .as(name).isInstanceOf(EventException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"NEGATIVE_CURSOR", "MISSING_THROUGH", "BEFORE_START", "AFTER_RANGE"})
    void invalidGenerationWindowsNeverProduceSlots(String scenario) {
        var schedule = new RecurrenceSchedule(START, RecurrencePattern.WEEKLY, 1,
                RecurrenceEndCondition.NEVER, null, null, null, null);
        int cursor = scenario.equals("NEGATIVE_CURSOR") ? -1 : 0;
        LocalDate through = switch (scenario) {
            case "MISSING_THROUGH" -> null;
            case "BEFORE_START" -> START.minusDays(1);
            case "AFTER_RANGE" -> LocalDate.of(2099, 1, 1);
            default -> START;
        };
        assertThatThrownBy(() -> schedule.next(cursor, through)).isInstanceOf(EventException.class);
    }

    @Test
    void inclusiveUntilAndCountKeepStableOccurrenceIndices() {
        var until = new RecurrenceSchedule(START, RecurrencePattern.WEEKLY, 2,
                RecurrenceEndCondition.UNTIL_DATE, LocalDate.of(2026, 1, 29), null, null, null);
        assertThat(until.next(0, LocalDate.of(2026, 12, 31)).slots())
                .containsExactly(new RecurrenceSchedule.Slot(0, START),
                        new RecurrenceSchedule.Slot(1, LocalDate.of(2026, 1, 15)),
                        new RecurrenceSchedule.Slot(2, LocalDate.of(2026, 1, 29)));
        assertThat(until.next(3, LocalDate.of(2026, 12, 31)).slots()).isEmpty();
        assertThat(until.next(999, LocalDate.of(2026, 12, 31)).hasMore()).isFalse();
        var one = new RecurrenceSchedule(START, RecurrencePattern.WEEKLY, 52,
                RecurrenceEndCondition.AFTER_COUNT, null, 1, null, null);
        assertThat(one.next(0, LocalDate.of(2028, 1, 1)).slots()).containsExactly(new RecurrenceSchedule.Slot(0, START));
        assertThat(one.next(0, LocalDate.of(2028, 1, 1)).hasMore()).isFalse();
    }

    @Test
    void lastSupportedDayIsGeneratedAndNoDateBeyondItIsReturned() {
        var schedule = new RecurrenceSchedule(RecurrenceSchedule.LAST_DATE, RecurrencePattern.YEARLY_SOLAR,
                52, RecurrenceEndCondition.NEVER, null, null, null, null);
        assertThat(schedule.next(0, RecurrenceSchedule.LAST_DATE).slots())
                .containsExactly(new RecurrenceSchedule.Slot(0, LocalDate.of(2098, 12, 31)));
    }

    @Test
    void leapMonthPoliciesChooseDistinctRealOccurrences() {
        LocalDate leapAnchor = VietnameseLunarCalendar.toSolar(new LunarDate(2023, 2, 1, true)).orElseThrow();
        LocalDate through = LocalDate.of(2027, 12, 31);
        var leapOnly = new RecurrenceSchedule(leapAnchor, RecurrencePattern.YEARLY_LUNAR, 1,
                RecurrenceEndCondition.NEVER, null, null, AnniversaryLeapPolicy.LEAP_ONLY,
                AnniversaryDay30Policy.LAST_DAY);
        var regular = new RecurrenceSchedule(leapAnchor, RecurrencePattern.YEARLY_LUNAR, 1,
                RecurrenceEndCondition.NEVER, null, null, AnniversaryLeapPolicy.REGULAR_MONTH,
                AnniversaryDay30Policy.LAST_DAY);
        var both = new RecurrenceSchedule(leapAnchor, RecurrencePattern.YEARLY_LUNAR, 1,
                RecurrenceEndCondition.NEVER, null, null, AnniversaryLeapPolicy.BOTH,
                AnniversaryDay30Policy.LAST_DAY);

        var leapDates = leapOnly.next(0, through).slots().stream().map(RecurrenceSchedule.Slot::date).toList();
        var regularDates = regular.next(0, through).slots().stream().map(RecurrenceSchedule.Slot::date).toList();
        var bothDates = both.next(0, through).slots().stream().map(RecurrenceSchedule.Slot::date).toList();
        assertThat(leapDates).containsExactly(leapAnchor);
        assertThat(regularDates).isNotEmpty().allSatisfy(date ->
                assertThat(VietnameseLunarCalendar.fromSolar(date).leapMonth()).isFalse());
        assertThat(bothDates).containsAll(leapDates).containsAll(regularDates);
        assertThat(bothDates).hasSize(leapDates.size() + regularDates.size());
    }
}
