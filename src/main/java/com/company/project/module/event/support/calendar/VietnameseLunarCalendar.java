package com.company.project.module.event.support.calendar;

import java.time.LocalDate;
import java.util.Optional;

/** Modern Vietnamese civil calendar, fixed UTC+7; not a historical calendar authority. */
public final class VietnameseLunarCalendar {
    private static final int OFFSET = 7;

    private VietnameseLunarCalendar() {
    }

    public record LunarDate(int year, int month, int day, boolean leapMonth) {
    }

    public static LunarDate fromSolar(LocalDate date) {
        if (date == null || date.getYear() < 1900 || date.getYear() > 2099) {
            throw new IllegalArgumentException("Supported solar years: 1900-2099");
        }
        return LunarAstronomy.solar2Lunar(date.getYear(), date.getMonthValue(), date.getDayOfMonth(), OFFSET);
    }

    public static Optional<LocalDate> toSolar(LunarDate date) {
        if (date == null || date.year() < 1900 || date.year() > 2099
                || date.month() < 1 || date.month() > 12 || date.day() < 1 || date.day() > 30) {
            return Optional.empty();
        }
        LocalDate solar = LunarAstronomy.lunar2Sonar(
                date.year(), date.month(), date.day(), date.leapMonth(), OFFSET);
        if (solar == null || solar.getYear() > 2099 || !date.equals(fromSolar(solar))) {
            return Optional.empty();
        }
        return Optional.of(solar);
    }
}
