package com.company.project.module.event.support;

import com.company.project.module.event.enums.RecurrenceEndCondition;
import com.company.project.module.event.enums.RecurrencePattern;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.familytree.enums.AnniversaryDay30Policy;
import com.company.project.module.familytree.enums.AnniversaryLeapPolicy;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecurrenceScheduleTest {
    private LocalDate d(String value) { return LocalDate.parse(value); }

    @Test
    void monthEndClampsWithoutMovingAnchor() {
        var schedule = new RecurrenceSchedule(d("2024-01-31"), RecurrencePattern.MONTHLY, 1,
                RecurrenceEndCondition.AFTER_COUNT, null, 4, null, null);
        assertThat(schedule.next(0, d("2024-12-31")).slots()).extracting(RecurrenceSchedule.Slot::date)
                .containsExactly(d("2024-01-31"), d("2024-02-29"), d("2024-03-31"), d("2024-04-30"));
        assertThat(schedule.next(4, d("2024-12-31")).slots()).isEmpty();
    }

    @Test
    void solarLeapDaySkipsAbsentYears() {
        var schedule = new RecurrenceSchedule(d("2024-02-29"), RecurrencePattern.YEARLY_SOLAR, 1,
                RecurrenceEndCondition.NEVER, null, null, null, null);
        assertThat(schedule.next(0, d("2029-12-31")).slots()).extracting(RecurrenceSchedule.Slot::date)
                .containsExactly(d("2024-02-29"), d("2028-02-29"));
    }

    @Test
    void weeklyGenerationHasBoundedBatchesAndStableIndices() {
        var schedule = new RecurrenceSchedule(d("2026-01-01"), RecurrencePattern.WEEKLY, 1,
                RecurrenceEndCondition.NEVER, null, null, null, null);
        var first = schedule.next(0, d("2030-01-01"));
        var second = schedule.next(100, d("2030-01-01"));
        assertThat(first.slots()).hasSize(100);
        assertThat(first.hasMore()).isTrue();
        assertThat(second.slots().get(0).index()).isEqualTo(100);
        assertThat(second.slots().get(0).date()).isEqualTo(d("2026-01-01").plusWeeks(100));
        assertThat(schedule.next(200, d("2026-01-01")).slots()).isEmpty();
    }

    @Test
    void lunarNewYearUsesVietnameseCalendar() {
        var schedule = new RecurrenceSchedule(d("2024-02-10"), RecurrencePattern.YEARLY_LUNAR, 1,
                RecurrenceEndCondition.UNTIL_DATE, d("2026-12-31"), null,
                AnniversaryLeapPolicy.REGULAR_MONTH, AnniversaryDay30Policy.LAST_DAY);
        assertThat(schedule.next(0, d("2026-12-31")).slots()).extracting(RecurrenceSchedule.Slot::date)
                .containsExactly(d("2024-02-10"), d("2025-01-29"), d("2026-02-17"));
    }

    @Test
    void invalidLimitsAndMissingLunarPolicyRejected() {
        assertThatThrownBy(() -> new RecurrenceSchedule(d("2026-01-01"), RecurrencePattern.WEEKLY, 0,
                RecurrenceEndCondition.NEVER, null, null, null, null)).isInstanceOf(EventException.class);
        assertThatThrownBy(() -> new RecurrenceSchedule(d("2026-01-01"), RecurrencePattern.YEARLY_LUNAR, 1,
                RecurrenceEndCondition.NEVER, null, null, null, null)).isInstanceOf(EventException.class);
    }
}
