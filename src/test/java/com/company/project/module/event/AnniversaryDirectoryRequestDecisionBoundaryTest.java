package com.company.project.module.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.event.dto.request.AnniversaryDirectoryRequest;
import com.company.project.module.event.exception.EventException;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;

class AnniversaryDirectoryRequestDecisionBoundaryTest {
    @Test
    void constructorRejectsIndependentBoundsAndBrokenRanges() {
        assertInvalid(1899, null, null, null, null, 0, 20);
        assertInvalid(2099, null, null, null, null, 0, 20);
        assertInvalid(2026, 0, null, null, null, 0, 20);
        assertInvalid(2026, 13, null, null, null, 0, 20);
        assertInvalid(2026, null, null, null, null, -1, 20);
        assertInvalid(2026, null, null, null, null, 0, 0);
        assertInvalid(2026, null, null, null, null, 0, 101);
        assertInvalid(2026, null, null, null, "x".repeat(121), 0, 20);
        assertInvalid(2026, null, null, null, "a\nb", 0, 20);
        assertInvalid(2026, null, LocalDate.of(2026, 1, 1), null, null, 0, 20);
        assertInvalid(2026, null, LocalDate.of(2026, 2, 1), LocalDate.of(2026, 1, 1), null, 0, 20);
        assertInvalid(2026, null, LocalDate.of(2025, 12, 31), LocalDate.of(2026, 1, 1), null, 0, 20);
        assertInvalid(2026, null, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), null, 0, 20);
        assertInvalid(2026, null, null, null, null, 30_000_000, 100);
    }

    @Test
    void constructorAcceptsBoundaryValues() {
        assertThat(new AnniversaryDirectoryRequest(1900, 1, null, null, null, 0, 1).year()).isEqualTo(1900);
        assertThat(new AnniversaryDirectoryRequest(2098, 12, LocalDate.of(2098, 1, 1),
                LocalDate.of(2098, 12, 31), "search", 100, 100).month()).isEqualTo(12);
    }

    @Test
    void fromQueryUsesDefaultsAndParsesCompleteRange() {
        var query = new LinkedMultiValueMap<String, String>();
        query.add("year", "2026");
        AnniversaryDirectoryRequest defaults = AnniversaryDirectoryRequest.fromQuery(query);
        assertThat(defaults.page()).isZero();
        assertThat(defaults.size()).isEqualTo(20);
        assertThat(defaults.month()).isNull();

        query.add("month", "7");
        query.add("from", "2026-07-01");
        query.add("to", "2026-07-31");
        query.add("search", "Nguyen");
        query.add("page", "2");
        query.add("size", "30");
        AnniversaryDirectoryRequest parsed = AnniversaryDirectoryRequest.fromQuery(query);
        assertThat(parsed.month()).isEqualTo(7);
        assertThat(parsed.from()).isEqualTo(LocalDate.of(2026, 7, 1));
        assertThat(parsed.to()).isEqualTo(LocalDate.of(2026, 7, 31));
        assertThat(parsed.search()).isEqualTo("Nguyen");
        assertThat(parsed.page()).isEqualTo(2);
        assertThat(parsed.size()).isEqualTo(30);
    }

    @Test
    void fromQueryRejectsBadYearIntegerDateAndUnknownParameter() {
        assertQueryInvalid("year", "26");
        assertQueryInvalid("year", "abcd");

        var badMonth = query();
        badMonth.add("month", "-1");
        assertThatThrownBy(() -> AnniversaryDirectoryRequest.fromQuery(badMonth)).isInstanceOf(EventException.class);

        var badDate = query();
        badDate.add("from", "2026-02-30");
        badDate.add("to", "2026-03-01");
        assertThatThrownBy(() -> AnniversaryDirectoryRequest.fromQuery(badDate)).isInstanceOf(EventException.class);

        var unknown = query();
        unknown.add("extra", "1");
        assertThatThrownBy(() -> AnniversaryDirectoryRequest.fromQuery(unknown)).isInstanceOf(EventException.class);
    }

    @Test
    void includesAppliesYearMonthAndOptionalRangeTogether() {
        AnniversaryDirectoryRequest allYear = new AnniversaryDirectoryRequest(2026, null, null, null, null, 0, 20);
        assertThat(allYear.includes(LocalDate.of(2026, 1, 1))).isTrue();
        assertThat(allYear.includes(LocalDate.of(2025, 12, 31))).isFalse();

        AnniversaryDirectoryRequest july = new AnniversaryDirectoryRequest(2026, 7,
                LocalDate.of(2026, 7, 10), LocalDate.of(2026, 7, 20), null, 0, 20);
        assertThat(july.includes(LocalDate.of(2026, 7, 10))).isTrue();
        assertThat(july.includes(LocalDate.of(2026, 7, 20))).isTrue();
        assertThat(july.includes(LocalDate.of(2026, 7, 9))).isFalse();
        assertThat(july.includes(LocalDate.of(2026, 7, 21))).isFalse();
        assertThat(july.includes(LocalDate.of(2026, 8, 15))).isFalse();
    }

    private LinkedMultiValueMap<String, String> query() {
        var query = new LinkedMultiValueMap<String, String>();
        query.add("year", "2026");
        return query;
    }

    private void assertQueryInvalid(String key, String value) {
        var query = new LinkedMultiValueMap<String, String>();
        query.add(key, value);
        assertThatThrownBy(() -> AnniversaryDirectoryRequest.fromQuery(query)).isInstanceOf(EventException.class);
    }

    private void assertInvalid(int year, Integer month, LocalDate from, LocalDate to, String search, int page, int size) {
        assertThatThrownBy(() -> new AnniversaryDirectoryRequest(year, month, from, to, search, page, size))
                .isInstanceOf(EventException.class);
    }
}
