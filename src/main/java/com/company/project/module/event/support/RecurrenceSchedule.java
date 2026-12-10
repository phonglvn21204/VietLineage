package com.company.project.module.event.support;

import com.company.project.module.event.enums.RecurrenceEndCondition;
import com.company.project.module.event.enums.RecurrencePattern;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.support.calendar.VietnameseLunarCalendar;
import com.company.project.module.event.support.calendar.VietnameseLunarCalendar.LunarDate;
import com.company.project.module.familytree.enums.AnniversaryDay30Policy;
import com.company.project.module.familytree.enums.AnniversaryLeapPolicy;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Stable calendar slots; indices count real occurrences, not skipped calendar dates. */
public record RecurrenceSchedule(LocalDate start, RecurrencePattern pattern, int interval,
        RecurrenceEndCondition end, LocalDate until, Integer count,
        AnniversaryLeapPolicy leapPolicy, AnniversaryDay30Policy dayPolicy) {
    public static final LocalDate LAST_DATE = LocalDate.of(2098, 12, 31);
    public static final int BATCH_SIZE = 100;

    public RecurrenceSchedule {
        if (start == null || start.getYear() < 1901 || start.isAfter(LAST_DATE)
                || pattern == null || end == null || interval < 1 || interval > 52) {
            throw EventException.invalidRequest();
        }
        if (end == RecurrenceEndCondition.NEVER && (until != null || count != null)
                || end == RecurrenceEndCondition.UNTIL_DATE && (until == null || until.isBefore(start)
                        || until.isAfter(LAST_DATE) || count != null)
                || end == RecurrenceEndCondition.AFTER_COUNT && (until != null || count == null
                        || count < 1 || count > 100)) {
            throw EventException.invalidRequest();
        }
        if (pattern == RecurrencePattern.YEARLY_LUNAR) {
            if (leapPolicy == null || leapPolicy == AnniversaryLeapPolicy.UNSPECIFIED
                    || dayPolicy == null || dayPolicy == AnniversaryDay30Policy.UNSPECIFIED) {
                throw EventException.invalidRequest();
            }
        } else if (leapPolicy != null || dayPolicy != null) {
            throw EventException.invalidRequest();
        }
    }

    public record Slot(int index, LocalDate date) {}
    public record Batch(List<Slot> slots, boolean hasMore) {}

    public Batch next(int cursor, LocalDate through) {
        if (cursor < 0 || through == null || through.isBefore(start) || through.isAfter(LAST_DATE)) {
            throw EventException.invalidRequest();
        }
        LocalDate limit = until != null && until.isBefore(through) ? until : through;
        List<LocalDate> dates = new ArrayList<>();
        if (pattern == RecurrencePattern.YEARLY_LUNAR) {
            LunarDate anchor = VietnameseLunarCalendar.fromSolar(start);
            // The policy applies only to a leap-month anchor, like the anniversary calculator.
            for (int year = anchor.year(); year <= limit.getYear(); year += interval) {
                List<Boolean> kinds = !anchor.leapMonth() ? List.of(false) : switch (leapPolicy) {
                    case LEAP_ONLY -> List.of(true);
                    case REGULAR_MONTH -> List.of(false);
                    case BOTH -> List.of(false, true);
                    default -> throw EventException.invalidRequest();
                };
                for (boolean leap : kinds) {
                    if (VietnameseLunarCalendar.toSolar(new LunarDate(year, anchor.month(), 1, leap)).isEmpty()) {
                        continue;
                    }
                    var date = VietnameseLunarCalendar.toSolar(new LunarDate(year, anchor.month(), anchor.day(), leap));
                    if (date.isEmpty() && anchor.day() == 30 && dayPolicy == AnniversaryDay30Policy.LAST_DAY) {
                        date = VietnameseLunarCalendar.toSolar(new LunarDate(year, anchor.month(), 29, leap));
                    }
                    date.filter(d -> !d.isBefore(start) && !d.isAfter(limit)).ifPresent(dates::add);
                }
            }
            dates.sort(Comparator.naturalOrder());
        } else {
            // Always advance from the original anchor; February must not shift later months.
            for (int n = 0; ; n++) {
                long offset = (long) n * interval;
                LocalDate date;
                if (pattern == RecurrencePattern.WEEKLY) {
                    date = start.plusWeeks(offset);
                } else if (pattern == RecurrencePattern.MONTHLY) {
                    YearMonth month = YearMonth.from(start).plusMonths(offset);
                    date = month.atDay(Math.min(start.getDayOfMonth(), month.lengthOfMonth()));
                } else {
                    YearMonth month = YearMonth.from(start).plusYears(offset);
                    if (month.atDay(1).isAfter(limit)) break;
                    if (start.getDayOfMonth() > month.lengthOfMonth()) continue;
                    date = month.atDay(start.getDayOfMonth());
                }
                if (date.isAfter(limit)) break;
                dates.add(date);
            }
        }
        int total = count == null ? dates.size() : Math.min(count, dates.size());
        int from = Math.min(cursor, total);
        int to = Math.min(total, from + BATCH_SIZE);
        List<Slot> result = new ArrayList<>();
        for (int i = from; i < to; i++) result.add(new Slot(i, dates.get(i)));
        return new Batch(List.copyOf(result), to < total);
    }
}
