package com.company.project.module.event.support;

import com.company.project.module.event.dto.response.AnniversaryPreviewResponse.Occurrence;
import com.company.project.module.event.support.calendar.VietnameseLunarCalendar;
import com.company.project.module.event.support.calendar.VietnameseLunarCalendar.LunarDate;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.AnniversaryDay30Policy;
import com.company.project.module.familytree.enums.AnniversaryLeapPolicy;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.GenealogyCalendar;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class AnniversaryCalculator {
    private AnniversaryCalculator() {
    }

    public record Result(String reason, List<Occurrence> occurrences) {
    }

    public static Result calculate(GenealogyDate source, int year,
            AnniversaryLeapPolicy leapPolicy, AnniversaryDay30Policy dayPolicy) {
        if (year < 1900 || year > 2098) {
            throw new IllegalArgumentException("Supported anniversary years: 1900-2098");
        }
        if (source == null || source.getPrecision() != DatePrecision.DAY
                || source.getQualifier() != DateQualifier.EXACT
                || source.getMonth() == null || source.getDay() == null) {
            return new Result("EXACT_ANNIVERSARY_REQUIRED", List.of());
        }
        source.validate();
        if (source.getYear() != null) {
            return new Result("RECURRING_DATE_REQUIRED", List.of());
        }
        if (source.getCalendar() == GenealogyCalendar.SOLAR) {
            try {
                return new Result("READY", List.of(new Occurrence(
                        LocalDate.of(year, source.getMonth(), source.getDay()), false, false)));
            } catch (DateTimeException ex) {
                return new Result("SOLAR_DATE_ABSENT", List.of());
            }
        }
        if (source.getCalendar() != GenealogyCalendar.LUNAR || source.getLeapMonth() == null) {
            return new Result("LUNAR_MONTH_KIND_REQUIRED", List.of());
        }
        if (source.getLeapMonth() && (leapPolicy == null || leapPolicy == AnniversaryLeapPolicy.UNSPECIFIED)) {
            return new Result("LEAP_POLICY_REQUIRED", List.of());
        }
        List<Boolean> slots = !source.getLeapMonth() ? List.of(false) : switch (leapPolicy) {
            case LEAP_ONLY -> List.of(true);
            case REGULAR_MONTH -> List.of(false);
            case BOTH -> List.of(false, true);
            case UNSPECIFIED -> List.of();
        };
        List<Occurrence> dates = new ArrayList<>();
        for (boolean leap : slots) {
            if (VietnameseLunarCalendar.toSolar(new LunarDate(year, source.getMonth(), 1, leap)).isEmpty()) {
                continue;
            }
            var solar = VietnameseLunarCalendar.toSolar(new LunarDate(year, source.getMonth(), source.getDay(), leap));
            boolean adjusted = false;
            if (solar.isEmpty() && source.getDay() == 30) {
                if (dayPolicy == null || dayPolicy == AnniversaryDay30Policy.UNSPECIFIED) {
                    return new Result("DAY30_POLICY_REQUIRED", List.of());
                }
                if (dayPolicy == AnniversaryDay30Policy.LAST_DAY) {
                    solar = VietnameseLunarCalendar.toSolar(new LunarDate(year, source.getMonth(), 29, leap));
                    adjusted = true;
                }
            }
            if (solar.isPresent()) {
                dates.add(new Occurrence(solar.get(), leap, adjusted));
            }
        }
        dates.sort(Comparator.comparing(Occurrence::solarDate));
        return new Result(dates.isEmpty() ? "NO_OCCURRENCE" : "READY", List.copyOf(dates));
    }
}
