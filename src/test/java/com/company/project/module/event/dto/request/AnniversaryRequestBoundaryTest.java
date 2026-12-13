package com.company.project.module.event.dto.request;

import com.company.project.module.event.exception.EventException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnniversaryRequestBoundaryTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void generationRequiresBoundedYearWholeSecondAndNonnegativeVersions() throws Exception {
        var valid = GenerateAnniversaryRequest.fromJson(json.readTree(
                "{\"year\":2026,\"time\":\"09:30:00\",\"name\":\"Ancestor day\","
                + "\"expectedTreeVersion\":0,\"expectedMemberVersion\":2}"));
        assertThat(valid.year()).isEqualTo(2026);
        assertThat(valid.responsibleUserId()).isNull();
        for (String raw : new String[]{
                "{\"time\":\"09:30:00\",\"name\":\"Ancestor day\",\"expectedTreeVersion\":0,\"expectedMemberVersion\":2}",
                "{\"year\":2026,\"name\":\"Ancestor day\",\"expectedTreeVersion\":0,\"expectedMemberVersion\":2}",
                "{\"year\":2026,\"time\":\"09:30:00\",\"name\":\"Ancestor day\",\"expectedMemberVersion\":2}",
                "{\"year\":2026,\"time\":\"09:30:00\",\"name\":\"Ancestor day\",\"expectedTreeVersion\":1.5,\"expectedMemberVersion\":2}",
                "{\"year\":2026,\"time\":\"09:30:00\",\"name\":\"Ancestor day\",\"expectedTreeVersion\":0,\"expectedMemberVersion\":\"2\"}",
                "{\"year\":1899,\"time\":\"09:30:00\",\"name\":\"Ancestor day\",\"expectedTreeVersion\":0,\"expectedMemberVersion\":2}",
                "{\"year\":2099,\"time\":\"09:30:00\",\"name\":\"Ancestor day\",\"expectedTreeVersion\":0,\"expectedMemberVersion\":2}",
                "{\"year\":\"2026\",\"time\":\"09:30:00\",\"name\":\"Ancestor day\",\"expectedTreeVersion\":0,\"expectedMemberVersion\":2}",
                "{\"year\":2026,\"time\":\"09:30\",\"name\":\"Ancestor day\",\"expectedTreeVersion\":0,\"expectedMemberVersion\":2}",
                "{\"year\":2026,\"time\":\"25:30:00\",\"name\":\"Ancestor day\",\"expectedTreeVersion\":0,\"expectedMemberVersion\":2}",
                "{\"year\":2026,\"time\":\"09:30:00\",\"name\":\"Ancestor day\",\"expectedTreeVersion\":-1,\"expectedMemberVersion\":2}",
                "{\"year\":2026,\"time\":\"09:30:00\",\"name\":\"Ancestor day\",\"expectedTreeVersion\":0,\"expectedMemberVersion\":9223372036854775808}",
                "{\"year\":2026,\"time\":\"09:30:00\",\"name\":\"Ancestor day\",\"expectedTreeVersion\":0,\"expectedMemberVersion\":2,\"unexpected\":1}"}) {
            assertThatThrownBy(() -> GenerateAnniversaryRequest.fromJson(json.readTree(raw)))
                    .isInstanceOf(EventException.class);
        }
        for (Runnable invalid : new Runnable[]{
                () -> new GenerateAnniversaryRequest(1899, LocalTime.NOON, "Ancestor day", 0, 0),
                () -> new GenerateAnniversaryRequest(2099, LocalTime.NOON, "Ancestor day", 0, 0),
                () -> new GenerateAnniversaryRequest(2026, null, "Ancestor day", 0, 0),
                () -> new GenerateAnniversaryRequest(2026, LocalTime.of(9, 30, 0, 1), "Ancestor day", 0, 0),
                () -> new GenerateAnniversaryRequest(2026, LocalTime.NOON, "Ancestor day", -1, 0),
                () -> new GenerateAnniversaryRequest(2026, LocalTime.NOON, "Ancestor day", 0, -1)}) {
            assertThatThrownBy(invalid::run).isInstanceOf(EventException.class);
        }
    }

    @Test
    void directoryQueryRejectsInvalidBoundsAndMatchesInclusiveDates() {
        var valid = new AnniversaryDirectoryRequest(2026, 7, LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 7, 31), null, 0, 20);
        assertThat(valid.includes(LocalDate.of(2026, 7, 1))).isTrue();
        assertThat(valid.includes(LocalDate.of(2026, 7, 31))).isTrue();
        assertThat(valid.includes(LocalDate.of(2026, 6, 30))).isFalse();
        assertThat(valid.includes(LocalDate.of(2027, 7, 1))).isFalse();
        for (int[] bounds : new int[][]{{1899, 7, 0, 20}, {2099, 7, 0, 20},
                {2026, 0, 0, 20}, {2026, 13, 0, 20}, {2026, 7, -1, 20},
                {2026, 7, 0, 0}, {2026, 7, 0, 101}, {2026, 7, Integer.MAX_VALUE, 100}}) {
            assertThatThrownBy(() -> new AnniversaryDirectoryRequest(bounds[0], bounds[1], null, null,
                    null, bounds[2], bounds[3])).isInstanceOf(EventException.class);
        }
        for (LocalDate[] range : new LocalDate[][]{
                {LocalDate.of(2026, 1, 1), null},
                {null, LocalDate.of(2026, 1, 1)},
                {LocalDate.of(2026, 2, 1), LocalDate.of(2026, 1, 1)},
                {LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1)},
                {LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1)}}) {
            assertThatThrownBy(() -> new AnniversaryDirectoryRequest(2026, null, range[0], range[1],
                    null, 0, 20)).isInstanceOf(EventException.class);
        }
        assertThatThrownBy(() -> new AnniversaryDirectoryRequest(2026, null, null, null,
                "a".repeat(121), 0, 20)).isInstanceOf(EventException.class);
        assertThatThrownBy(() -> new AnniversaryDirectoryRequest(2026, null, null, null,
                "bad\nsearch", 0, 20)).isInstanceOf(EventException.class);
    }

    @Test
    void directoryQueryRejectsMalformedNumbersAndDatesBeforeListing() {
        var query = new LinkedMultiValueMap<String, String>();
        query.add("year", "2026");
        assertThat(AnniversaryDirectoryRequest.fromQuery(query).size()).isEqualTo(20);
        for (String year : new String[]{"", "26", "abcd", "2099"}) {
            query.set("year", year);
            assertThatThrownBy(() -> AnniversaryDirectoryRequest.fromQuery(query))
                    .isInstanceOf(EventException.class);
        }
        query.set("year", "2026");
        for (String page : new String[]{"-1", "1.2", "999999999999999999999"}) {
            query.set("page", page);
            assertThatThrownBy(() -> AnniversaryDirectoryRequest.fromQuery(query))
                    .isInstanceOf(EventException.class);
        }
        query.remove("page");
        for (String date : new String[]{"2026/01/01", "2026-02-30"}) {
            query.set("from", date);
            query.set("to", "2026-12-31");
            assertThatThrownBy(() -> AnniversaryDirectoryRequest.fromQuery(query))
                    .isInstanceOf(EventException.class);
        }
    }
}
