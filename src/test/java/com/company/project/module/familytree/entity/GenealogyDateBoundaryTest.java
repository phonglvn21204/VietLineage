package com.company.project.module.familytree.entity;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import java.time.LocalDate;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GenealogyDateBoundaryTest {
    private static GenealogyDate day() {
        return GenealogyDate.exact(LocalDate.of(2000, 2, 29));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidDates")
    void rejectsContradictorySourceDates(String scenario, Consumer<GenealogyDate> change, String message) {
        GenealogyDate value = day();
        change.accept(value);
        assertThatThrownBy(value::validate).as(scenario)
                .isInstanceOf(BadRequestException.class).hasMessage(message);
    }

    private static Stream<Arguments> invalidDates() {
        return Stream.of(
                invalid("missing calendar", d -> d.setCalendar(null), "Date calendar, precision and qualifier are required"),
                invalid("missing precision", d -> d.setPrecision(null), "Date calendar, precision and qualifier are required"),
                invalid("missing qualifier", d -> d.setQualifier(null), "Date calendar, precision and qualifier are required"),
                invalid("oversized source", d -> d.setRawText("x".repeat(501)), "Date source text is too long"),
                invalid("zero year", d -> d.setYear(0), "Invalid date year"),
                invalid("year after 9999", d -> d.setYear(10000), "Invalid date year"),
                invalid("zero month", d -> d.setMonth(0), "Invalid date month"),
                invalid("month after 12", d -> d.setMonth(13), "Invalid date month"),
                invalid("zero day", d -> d.setDay(0), "Invalid date day"),
                invalid("day after 31", d -> d.setDay(32), "Invalid date day"),
                invalid("day without month", d -> d.setMonth(null), "Invalid date day"),
                invalid("year precision without year", d -> { d.setPrecision(DatePrecision.YEAR); d.setYear(null); d.setMonth(null); d.setDay(null); }, "Date components disagree with precision"),
                invalid("year precision with month", d -> { d.setPrecision(DatePrecision.YEAR); d.setDay(null); }, "Date components disagree with precision"),
                invalid("month precision without year", d -> { d.setPrecision(DatePrecision.MONTH); d.setYear(null); d.setDay(null); }, "Date components disagree with precision"),
                invalid("month precision without month", d -> { d.setPrecision(DatePrecision.MONTH); d.setMonth(null); d.setDay(null); }, "Date components disagree with precision"),
                invalid("month precision with day", d -> d.setPrecision(DatePrecision.MONTH), "Date components disagree with precision"),
                invalid("day precision without components", d -> { d.setMonth(null); d.setDay(null); }, "Date components disagree with precision"),
                invalid("day precision without day", d -> d.setDay(null), "Date components disagree with precision"),
                invalid("unknown precision with year", d -> { d.setPrecision(DatePrecision.UNKNOWN); d.setMonth(null); d.setDay(null); }, "Date components disagree with precision"),
                invalid("unknown precision with month", d -> { d.setPrecision(DatePrecision.UNKNOWN); d.setYear(null); d.setDay(null); }, "Date components disagree with precision"),
                invalid("unknown precision with day", d -> { d.setPrecision(DatePrecision.UNKNOWN); d.setYear(null); }, "Date components disagree with precision"),
                invalid("solar leap month", d -> d.setLeapMonth(true), "Leap months apply only to lunar dates"),
                invalid("range on lunar calendar", d -> { unknown(d); d.setCalendar(GenealogyCalendar.LUNAR); d.setQualifier(DateQualifier.RANGE); d.setRangeStart(LocalDate.of(1900, 1, 1)); }, "Date range requires solar bounds"),
                invalid("range with exact components", d -> { d.setQualifier(DateQualifier.RANGE); d.setRangeStart(LocalDate.of(1900, 1, 1)); }, "Date range requires solar bounds"),
                invalid("range without bounds", d -> { unknown(d); d.setQualifier(DateQualifier.RANGE); }, "Date range requires solar bounds"),
                invalid("start bound on exact date", d -> d.setRangeStart(LocalDate.of(1900, 1, 1)), "Range bounds require RANGE qualifier"),
                invalid("end bound on exact date", d -> d.setRangeEnd(LocalDate.of(1900, 1, 1)), "Range bounds require RANGE qualifier"),
                invalid("reversed bounds", d -> { range(d); d.setRangeStart(LocalDate.of(2001, 1, 1)); d.setRangeEnd(LocalDate.of(2000, 1, 1)); }, "Date range is reversed"),
                invalid("range start before year one", d -> { range(d); d.setRangeStart(LocalDate.of(0, 1, 1)); }, "Invalid date range year"),
                invalid("range start after 9999", d -> { range(d); d.setRangeStart(LocalDate.of(10000, 1, 1)); }, "Invalid date range year"),
                invalid("range end before year one", d -> { range(d); d.setRangeEnd(LocalDate.of(0, 1, 1)); }, "Invalid date range year"),
                invalid("range end after 9999", d -> { range(d); d.setRangeEnd(LocalDate.of(10000, 1, 1)); }, "Invalid date range year"),
                invalid("unknown calendar with year", d -> { d.setCalendar(GenealogyCalendar.UNSPECIFIED); d.setPrecision(DatePrecision.YEAR); d.setMonth(null); d.setDay(null); }, "Unspecified calendar retains source text only"),
                invalid("unknown calendar with month", d -> { d.setCalendar(GenealogyCalendar.UNSPECIFIED); d.setYear(null); }, "Unspecified calendar retains source text only"),
                invalid("lunar before date", d -> { d.setCalendar(GenealogyCalendar.LUNAR); d.setQualifier(DateQualifier.BEFORE); }, "Before/after dates require a known solar year"),
                invalid("after date without year", d -> { d.setYear(null); d.setQualifier(DateQualifier.AFTER); }, "Before/after dates require a known solar year"));
    }

    private static Arguments invalid(String name, Consumer<GenealogyDate> change, String message) {
        return Arguments.of(name, change, message);
    }

    private static void unknown(GenealogyDate value) {
        value.setPrecision(DatePrecision.UNKNOWN);
        value.setYear(null);
        value.setMonth(null);
        value.setDay(null);
    }

    private static void range(GenealogyDate value) {
        unknown(value);
        value.setQualifier(DateQualifier.RANGE);
    }

    @ParameterizedTest(name = "{0}/{1}")
    @MethodSource("bounds")
    void conservativeBoundsRespectPrecisionAndQualifier(DatePrecision precision, DateQualifier qualifier,
            Integer month, Integer day, String first, String last) {
        GenealogyDate value = GenealogyDate.builder().calendar(GenealogyCalendar.SOLAR)
                .precision(precision).qualifier(qualifier).year(2000).month(month).day(day).build();
        value.validate();
        assertThat(value.earliest()).isEqualTo(first == null ? null : LocalDate.parse(first));
        assertThat(value.latest()).isEqualTo(last == null ? null : LocalDate.parse(last));
    }

    private static Stream<Arguments> bounds() {
        return Stream.of(
                Arguments.of(DatePrecision.MONTH, DateQualifier.EXACT, 2, null, "2000-02-01", "2000-02-29"),
                Arguments.of(DatePrecision.MONTH, DateQualifier.BEFORE, 2, null, null, "2000-01-31"),
                Arguments.of(DatePrecision.MONTH, DateQualifier.AFTER, 2, null, "2000-03-01", null),
                Arguments.of(DatePrecision.DAY, DateQualifier.EXACT, 2, 29, "2000-02-29", "2000-02-29"),
                Arguments.of(DatePrecision.DAY, DateQualifier.BEFORE, 2, 29, null, "2000-02-28"),
                Arguments.of(DatePrecision.DAY, DateQualifier.AFTER, 2, 29, "2000-03-01", null),
                Arguments.of(DatePrecision.MONTH, DateQualifier.UNKNOWN, 2, null, null, null));
    }

    @Test
    void openAndEqualRangeBoundsAreRetainedWithoutInventingAnExactDate() {
        GenealogyDate value = day();
        range(value);
        value.setRawText("x".repeat(500));
        value.setRangeEnd(LocalDate.of(9999, 12, 31));
        value.validate();
        assertThat(value.earliest()).isNull();
        assertThat(value.latest()).isEqualTo("9999-12-31");
        assertThat(value.exactSolarDate()).isNull();
        value.setRangeStart(value.getRangeEnd());
        assertThatCode(value::validate).doesNotThrowAnyException();
        assertThat(value.earliest()).isEqualTo(value.latest());
        assertThat(GenealogyDate.exact(null)).isNull();
    }

    @Test
    void unknownSolarAndUnspecifiedDatesHaveNoComputedBounds() {
        GenealogyDate value = day();
        unknown(value);
        value.setQualifier(DateQualifier.UNKNOWN);
        value.validate();
        assertThat(value.earliest()).isNull();
        assertThat(value.latest()).isNull();
        value.setCalendar(GenealogyCalendar.UNSPECIFIED);
        value.validate();
        assertThat(value.exactSolarDate()).isNull();
        assertThat(value.earliest()).isNull();
        assertThat(value.latest()).isNull();
    }
}
