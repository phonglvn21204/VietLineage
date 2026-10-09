package com.company.project.module.familytree.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.GenealogyCalendar;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

class GenealogyDateTest {
    @Test
    void yearOnlyPreservesPrecisionWithoutExactDate() {
        GenealogyDate d = solar(DatePrecision.YEAR, DateQualifier.EXACT, 1900, null, null);
        d.validate();
        assertThat(d.exactSolarDate()).isNull();
        assertThat(d.earliest()).isEqualTo("1900-01-01");
        assertThat(d.latest()).isEqualTo("1900-12-31");
        assertThat(d.getMonth()).isNull();
    }

    @Test
    void lunarLeapStatusCanRemainUnknown() {
        GenealogyDate d = solar(DatePrecision.DAY, DateQualifier.EXACT, null, 7, 15);
        d.setCalendar(GenealogyCalendar.LUNAR);
        d.validate();
        assertThat(d.getLeapMonth()).isNull();
        assertThat(d.exactSolarDate()).isNull();
        assertThat(d.earliest()).isNull();
        assertThat(d.latest()).isNull();
    }

    @Test
    void approximationHasNoInventedBounds() {
        GenealogyDate d = solar(DatePrecision.YEAR, DateQualifier.APPROXIMATE, 1900, null, null);
        d.validate();
        assertThat(d.earliest()).isNull();
        assertThat(d.latest()).isNull();
    }

    @Test
    void beforeAfterAreConservativeForWholeYear() {
        GenealogyDate d = solar(DatePrecision.YEAR, DateQualifier.BEFORE, 1900, null, null);
        d.validate();
        assertThat(d.latest()).isEqualTo("1899-12-31");
        assertThat(d.earliest()).isNull();
        d.setQualifier(DateQualifier.AFTER);
        assertThat(d.earliest()).isEqualTo("1901-01-01");
        assertThat(d.latest()).isNull();
    }

    @Test
    void dateRangeAllowsOpenBound() {
        GenealogyDate d = solar(DatePrecision.UNKNOWN, DateQualifier.RANGE, null, null, null);
        d.setRangeStart(LocalDate.of(1900, 1, 1));
        d.validate();
        assertThat(d.earliest()).isEqualTo("1900-01-01");
        assertThat(d.latest()).isNull();
    }

    @Test
    void invalidGregorianDatesAreRejectedIncludingUnknownYearAnniversary() {
        assertThatThrownBy(
                        () -> solar(DatePrecision.DAY, DateQualifier.EXACT, 1900, 2, 29).validate())
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(
                        () -> solar(DatePrecision.DAY, DateQualifier.EXACT, null, 2, 30).validate())
                .isInstanceOf(BadRequestException.class);
        solar(DatePrecision.DAY, DateQualifier.EXACT, null, 2, 29).validate();
    }

    @Test
    void inconsistentComponentsAndLunarDayAreRejected() {
        assertThatThrownBy(
                        () ->
                                solar(DatePrecision.YEAR, DateQualifier.EXACT, 1900, 1, null)
                                        .validate())
                .isInstanceOf(BadRequestException.class);
        GenealogyDate d = solar(DatePrecision.DAY, DateQualifier.EXACT, 1900, 1, 31);
        d.setCalendar(GenealogyCalendar.LUNAR);
        assertThatThrownBy(d::validate).isInstanceOf(BadRequestException.class);
    }

    @Test
    void exactLegacyDateRoundTrips() {
        GenealogyDate d = GenealogyDate.exact(LocalDate.of(2000, 2, 29));
        d.validate();
        assertThat(d.exactSolarDate()).isEqualTo("2000-02-29");
    }

    private GenealogyDate solar(
            DatePrecision p, DateQualifier q, Integer year, Integer month, Integer day) {
        return GenealogyDate.builder()
                .calendar(GenealogyCalendar.SOLAR)
                .precision(p)
                .qualifier(q)
                .year(year)
                .month(month)
                .day(day)
                .build();
    }
}
