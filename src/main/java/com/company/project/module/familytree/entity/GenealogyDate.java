package com.company.project.module.familytree.entity;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.GenealogyCalendar;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;

/** A source date retains its precision and calendar; bounds never invent certainty. */
@Embeddable
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GenealogyDate {
    @Enumerated(EnumType.STRING)
    private GenealogyCalendar calendar;

    @Enumerated(EnumType.STRING)
    private DatePrecision precision;

    @Enumerated(EnumType.STRING)
    private DateQualifier qualifier;

    private Integer year;
    private Integer month;
    private Integer day;
    private Boolean leapMonth;
    private LocalDate rangeStart;
    private LocalDate rangeEnd;

    @Column(length = 500)
    private String rawText;

    public static GenealogyDate exact(LocalDate date) {
        return date == null
                ? null
                : builder()
                        .calendar(GenealogyCalendar.SOLAR)
                        .precision(DatePrecision.DAY)
                        .qualifier(DateQualifier.EXACT)
                        .year(date.getYear())
                        .month(date.getMonthValue())
                        .day(date.getDayOfMonth())
                        .leapMonth(false)
                        .build();
    }

    public void validate() {
        if (calendar == null || precision == null || qualifier == null) {
            throw new BadRequestException("Date calendar, precision and qualifier are required");
        }
        if (rawText != null && rawText.length() > 500) {
            throw new BadRequestException("Date source text is too long");
        }
        if (year != null && (year < 1 || year > 9999)) {
            throw new BadRequestException("Invalid date year");
        }
        if (month != null && (month < 1 || month > 12)) {
            throw new BadRequestException("Invalid date month");
        }
        if (day != null && (day < 1 || day > 31 || month == null)) {
            throw new BadRequestException("Invalid date day");
        }
        if (precision == DatePrecision.YEAR && (year == null || month != null || day != null)
                || precision == DatePrecision.MONTH
                        && (year == null || month == null || day != null)
                || precision == DatePrecision.DAY && (month == null || day == null)
                || precision == DatePrecision.UNKNOWN
                        && (year != null || month != null || day != null)) {
            throw new BadRequestException("Date components disagree with precision");
        }
        if (calendar == GenealogyCalendar.SOLAR && Boolean.TRUE.equals(leapMonth)) {
            throw new BadRequestException("Leap months apply only to lunar dates");
        }
        if (calendar == GenealogyCalendar.LUNAR && day != null && day > 30) {
            throw new BadRequestException("Invalid lunar day");
        }
        if (calendar == GenealogyCalendar.SOLAR && month != null) {
            try {
                YearMonth ym = YearMonth.of(year == null ? 2000 : year, month);
                if (day != null) {
                    ym.atDay(day);
                }
            } catch (DateTimeException ex) {
                throw new BadRequestException("Invalid solar date");
            }
        }
        if (qualifier == DateQualifier.RANGE) {
            if (calendar != GenealogyCalendar.SOLAR
                    || precision != DatePrecision.UNKNOWN
                    || rangeStart == null && rangeEnd == null) {
                throw new BadRequestException("Date range requires solar bounds");
            }
        } else if (rangeStart != null || rangeEnd != null) {
            throw new BadRequestException("Range bounds require RANGE qualifier");
        }
        if (rangeStart != null && rangeEnd != null && rangeEnd.isBefore(rangeStart)) {
            throw new BadRequestException("Date range is reversed");
        }
        if (rangeStart != null && (rangeStart.getYear() < 1 || rangeStart.getYear() > 9999)
                || rangeEnd != null && (rangeEnd.getYear() < 1 || rangeEnd.getYear() > 9999)) {
            throw new BadRequestException("Invalid date range year");
        }
        if (calendar == GenealogyCalendar.UNSPECIFIED
                && (year != null || month != null || day != null)) {
            throw new BadRequestException("Unspecified calendar retains source text only");
        }
        if (qualifier == DateQualifier.BEFORE || qualifier == DateQualifier.AFTER) {
            if (calendar != GenealogyCalendar.SOLAR || year == null) {
                throw new BadRequestException("Before/after dates require a known solar year");
            }
        }
    }

    public LocalDate exactSolarDate() {
        if (calendar != GenealogyCalendar.SOLAR
                || qualifier != DateQualifier.EXACT
                || precision != DatePrecision.DAY
                || year == null
                || month == null
                || day == null) {
            return null;
        }
        return LocalDate.of(year, month, day);
    }

    public LocalDate earliest() {
        if (calendar != GenealogyCalendar.SOLAR) {
            return null;
        }
        if (qualifier == DateQualifier.RANGE) {
            return rangeStart;
        }
        if (qualifier == DateQualifier.APPROXIMATE
                || qualifier == DateQualifier.UNKNOWN
                || qualifier == DateQualifier.BEFORE
                || year == null
                || precision == DatePrecision.UNKNOWN) {
            return null;
        }
        LocalDate bound = LocalDate.of(year, month == null ? 1 : month, day == null ? 1 : day);
        if (qualifier == DateQualifier.AFTER) {
            return lastComponentDate().plusDays(1);
        }
        return bound;
    }

    public LocalDate latest() {
        if (calendar != GenealogyCalendar.SOLAR) {
            return null;
        }
        if (qualifier == DateQualifier.RANGE) {
            return rangeEnd;
        }
        if (qualifier == DateQualifier.APPROXIMATE
                || qualifier == DateQualifier.UNKNOWN
                || qualifier == DateQualifier.AFTER
                || year == null
                || precision == DatePrecision.UNKNOWN) {
            return null;
        }
        if (qualifier == DateQualifier.BEFORE) {
            return LocalDate.of(year, month == null ? 1 : month, day == null ? 1 : day)
                    .minusDays(1);
        }
        return lastComponentDate();
    }

    private LocalDate lastComponentDate() {
        return day != null
                ? LocalDate.of(year, month, day)
                : month != null
                        ? YearMonth.of(year, month).atEndOfMonth()
                        : LocalDate.of(year, 12, 31);
    }
}
