package com.company.project.module.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.event.dto.request.GenerateAnniversaryRequest;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.support.AnniversaryCalculator;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.AnniversaryDay30Policy;
import com.company.project.module.familytree.enums.AnniversaryLeapPolicy;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class EventAnniversaryDecisionBoundaryTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void requestConstructorRejectsYearTimeVersionAndReferenceBoundaries() {
        assertRequestInvalid(1899, LocalTime.NOON, "A", 0, 0, null);
        assertRequestInvalid(2099, LocalTime.NOON, "A", 0, 0, null);
        assertRequestInvalid(2026, null, "A", 0, 0, null);
        assertRequestInvalid(2026, LocalTime.of(1, 2, 3, 1), "A", 0, 0, null);
        assertRequestInvalid(2026, LocalTime.NOON, "A", -1, 0, null);
        assertRequestInvalid(2026, LocalTime.NOON, "A", 0, -1, null);
        assertRequestInvalid(2026, LocalTime.NOON, "A", 0, 0, 0L);
    }

    @Test
    void requestConstructorNormalizesNameAndAllowsBoundaryYears() {
        var low = new GenerateAnniversaryRequest(1900, LocalTime.MIDNIGHT, "  Gio to  ", 0, 0, 1L);
        var high = new GenerateAnniversaryRequest(2098, LocalTime.of(23, 59, 59), "Le", 2, 3);

        assertThat(low.name()).isEqualTo("Gio to");
        assertThat(low.responsibleUserId()).isEqualTo(1L);
        assertThat(high.year()).isEqualTo(2098);
        assertThat(high.responsibleUserId()).isNull();
    }

    @Test
    void fromJsonRejectsMissingExtraBadTimeAndBadVersions() throws Exception {
        String valid = """
                {"year":2026,"time":"08:30:00","name":"Gio","expectedTreeVersion":1,"expectedMemberVersion":2}
                """;
        assertThatThrownBy(() -> GenerateAnniversaryRequest.fromJson(json.readTree("{}")))
                .isInstanceOf(EventException.class);
        assertThatThrownBy(() -> GenerateAnniversaryRequest.fromJson(json.readTree(valid.replace("}", ",\"extra\":1}"))))
                .isInstanceOf(EventException.class);
        assertThatThrownBy(() -> GenerateAnniversaryRequest.fromJson(json.readTree(valid.replace("08:30:00", "8:30"))))
                .isInstanceOf(EventException.class);
        assertThatThrownBy(() -> GenerateAnniversaryRequest.fromJson(json.readTree(valid.replace("\"expectedTreeVersion\":1", "\"expectedTreeVersion\":-1"))))
                .isInstanceOf(EventException.class);
        assertThatThrownBy(() -> GenerateAnniversaryRequest.fromJson(json.readTree(valid.replace("\"expectedMemberVersion\":2", "\"expectedMemberVersion\":1.5"))))
                .isInstanceOf(EventException.class);
    }

    @Test
    void fromJsonParsesOptionalResponsibleUser() throws Exception {
        var request = GenerateAnniversaryRequest.fromJson(json.readTree("""
                {"year":2026,"time":"08:30:00","name":" Gio ","expectedTreeVersion":1,
                 "expectedMemberVersion":2,"responsibleUserId":9}
                """));

        assertThat(request.time()).isEqualTo(LocalTime.of(8, 30));
        assertThat(request.name()).isEqualTo("Gio");
        assertThat(request.responsibleUserId()).isEqualTo(9L);
    }

    @Test
    void calculatorRejectsUnsupportedYearsAndRequiresExactRecurringDay() {
        assertThatThrownBy(() -> AnniversaryCalculator.calculate(null, 1899,
                AnniversaryLeapPolicy.REGULAR_MONTH, AnniversaryDay30Policy.EXACT_ONLY))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AnniversaryCalculator.calculate(null, 2099,
                AnniversaryLeapPolicy.REGULAR_MONTH, AnniversaryDay30Policy.EXACT_ONLY))
                .isInstanceOf(IllegalArgumentException.class);

        var missing = AnniversaryCalculator.calculate(null, 2026,
                AnniversaryLeapPolicy.REGULAR_MONTH, AnniversaryDay30Policy.EXACT_ONLY);
        assertThat(missing.reason()).isEqualTo("EXACT_ANNIVERSARY_REQUIRED");

        GenealogyDate fixedYear = recurring(GenealogyCalendar.SOLAR, 2020, 2, 1, false);
        assertThat(AnniversaryCalculator.calculate(fixedYear, 2026,
                AnniversaryLeapPolicy.REGULAR_MONTH, AnniversaryDay30Policy.EXACT_ONLY).reason())
                .isEqualTo("RECURRING_DATE_REQUIRED");
    }

    @Test
    void calculatorHandlesPresentAndAbsentSolarDates() {
        GenealogyDate leapDay = recurring(GenealogyCalendar.SOLAR, null, 2, 29, false);
        assertThat(AnniversaryCalculator.calculate(leapDay, 2028, null, null).reason()).isEqualTo("READY");
        assertThat(AnniversaryCalculator.calculate(leapDay, 2027, null, null).reason()).isEqualTo("SOLAR_DATE_ABSENT");
    }

    @Test
    void calculatorRequiresLunarMonthKindAndLeapPolicyWhenApplicable() {
        GenealogyDate missingKind = recurring(GenealogyCalendar.LUNAR, null, 8, 15, null);
        assertThat(AnniversaryCalculator.calculate(missingKind, 2026,
                AnniversaryLeapPolicy.REGULAR_MONTH, AnniversaryDay30Policy.EXACT_ONLY).reason())
                .isEqualTo("LUNAR_MONTH_KIND_REQUIRED");

        GenealogyDate leap = recurring(GenealogyCalendar.LUNAR, null, 4, 15, true);
        assertThat(AnniversaryCalculator.calculate(leap, 2026,
                AnniversaryLeapPolicy.UNSPECIFIED, AnniversaryDay30Policy.EXACT_ONLY).reason())
                .isEqualTo("LEAP_POLICY_REQUIRED");
        assertThat(AnniversaryCalculator.calculate(leap, 2026,
                null, AnniversaryDay30Policy.EXACT_ONLY).reason())
                .isEqualTo("LEAP_POLICY_REQUIRED");
    }

    private GenealogyDate recurring(GenealogyCalendar calendar, Integer year, Integer month, Integer day, Boolean leap) {
        return GenealogyDate.builder()
                .calendar(calendar)
                .precision(DatePrecision.DAY)
                .qualifier(DateQualifier.EXACT)
                .year(year)
                .month(month)
                .day(day)
                .leapMonth(leap)
                .build();
    }

    private void assertRequestInvalid(int year, LocalTime time, String name, long treeVersion,
            long memberVersion, Long responsible) {
        assertThatThrownBy(() -> new GenerateAnniversaryRequest(year, time, name, treeVersion, memberVersion, responsible))
                .isInstanceOf(EventException.class);
    }
}
