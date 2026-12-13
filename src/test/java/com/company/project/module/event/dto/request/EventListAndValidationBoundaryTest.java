package com.company.project.module.event.dto.request;

import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.support.EventValidation;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EventListAndValidationBoundaryTest {
    @Test
    void listQueryRejectsAmbiguousOrMissingParameterValues() {
        assertThatThrownBy(() -> EventListRequest.fromQuery(null)).isInstanceOf(EventException.class);
        var query = new LinkedMultiValueMap<String, String>();
        assertThat(EventListRequest.fromQuery(query).size()).isEqualTo(20);
        query.put("page", List.of("1", "2"));
        assertThatThrownBy(() -> EventListRequest.fromQuery(query)).isInstanceOf(EventException.class);
        query.put("page", List.of());
        assertThatThrownBy(() -> EventListRequest.fromQuery(query)).isInstanceOf(EventException.class);
        query.put("page", java.util.Collections.singletonList(null));
        assertThatThrownBy(() -> EventListRequest.fromQuery(query)).isInstanceOf(EventException.class);
        query.set("page", " ");
        assertThatThrownBy(() -> EventListRequest.fromQuery(query)).isInstanceOf(EventException.class);
        query.clear();
        query.set("unknown", "1");
        assertThatThrownBy(() -> EventListRequest.requireParameters(query, Set.of("page")))
                .isInstanceOf(EventException.class);
    }

    @Test
    void listWindowAndPageBudgetAreBounded() {
        for (int[] page : new int[][]{{-1, 20}, {0, 0}, {0, 101}, {Integer.MAX_VALUE, 100}}) {
            assertThatThrownBy(() -> new EventListRequest(page[0], page[1], null, null, null, null))
                    .isInstanceOf(EventException.class);
        }
        var start = LocalDateTime.of(2026, 1, 1, 0, 0);
        assertThatThrownBy(() -> new EventListRequest(0, 20, null, null, start, null))
                .isInstanceOf(EventException.class);
        assertThatThrownBy(() -> new EventListRequest(0, 20, null, null, start, start))
                .isInstanceOf(EventException.class);
        assertThat(new EventListRequest(0, 20, null, null, start, start.plusSeconds(1)).from())
                .isEqualTo(start);
    }

    @Test
    void namesDescriptionsAndDatesRejectControlCharactersAndInvalidPrecision() {
        assertThatThrownBy(() -> EventValidation.description("x".repeat(5001)))
                .isInstanceOf(EventException.class);
        assertThatThrownBy(() -> EventValidation.description("bad\u0001text"))
                .isInstanceOf(EventException.class);
        assertThat(EventValidation.description("\n  \t")).isNull();
        assertThatThrownBy(() -> EventValidation.times(null, LocalDateTime.of(2026, 1, 1, 0, 0)))
                .isInstanceOf(EventException.class);
        for (LocalDateTime date : new LocalDateTime[]{LocalDateTime.of(0, 1, 1, 0, 0),
                LocalDateTime.of(10000, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 1, 0, 0, 0, 1)}) {
            assertThatThrownBy(() -> EventValidation.date(date)).isInstanceOf(EventException.class);
        }
        assertThatThrownBy(() -> EventValidation.name("\u2003"))
                .isInstanceOf(EventException.class);
    }
}
