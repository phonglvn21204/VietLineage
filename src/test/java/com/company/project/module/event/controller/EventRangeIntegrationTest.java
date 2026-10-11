package com.company.project.module.event.controller;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.location.entity.Location;
import com.company.project.module.location.enums.LocationVisibility;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class EventRangeIntegrationTest extends EventIntegrationFixture {
    @ParameterizedTest
    @CsvSource({"-1,,false", "0,,true", "1,,true", "2,,false", "-2,-1,false",
            "-1,0,false", "-1,1,true", "-1,3,true", "0,2,true", "1,3,true", "2,3,false"})
    void halfOpenRangeUsesOverlapRatherThanOnlyStart(int start, Integer end, boolean included) throws Exception {
        Event event = event(EventStatus.PUBLISHED, START.plusHours(start),
                end == null ? null : START.plusHours(end), null, null);
        for (var caller : List.of(owner, reader)) {
            JsonNode result = send(caller, "GET", range(), null, 200);
            assertThat(ids(result)).containsExactlyElementsOf(included ? List.of(event.getId()) : List.of());
            assertThat(result.at("/data/totalElements").longValue()).isEqualTo(included ? 1 : 0);
        }
    }

    @Test
    void stablePagingKeepsTiesAndNullsAndEmptyPageTotals() throws Exception {
        Event undatedFirst = event(EventStatus.DRAFT, null, null, null, null);
        Event tieFirst = event(EventStatus.DRAFT);
        Event early = event(EventStatus.PUBLISHED, START.minusHours(1), null, null, null);
        Event tieSecond = event(EventStatus.CANCELLED);
        Event undatedSecond = event(EventStatus.DRAFT, null, null, null, null);
        List<Long> expected = List.of(early.getId(), tieFirst.getId(), tieSecond.getId(),
                undatedFirst.getId(), undatedSecond.getId());
        for (int pass = 0; pass < 2; pass++) {
            List<Long> actual = new ArrayList<>();
            for (int page = 0; page < 4; page++) {
                JsonNode result = send(owner, "GET", base + "?size=2&page=" + page, null, 200);
                actual.addAll(ids(result));
                assertThat(result.at("/data/totalElements").longValue()).isEqualTo(5);
                assertThat(result.at("/data/totalPages").intValue()).isEqualTo(3);
            }
            assertThat(actual).containsExactlyElementsOf(expected).doesNotHaveDuplicates();
        }
        assertThat(ids(send(owner, "GET", range(), null, 200)))
                .containsExactly(tieFirst.getId(), tieSecond.getId());
        assertThat(ids(send(reader, "GET", base, null, 200)))
                .containsExactly(early.getId(), tieSecond.getId());
    }

    @Test
    void hiddenRowsNeverFillPagesOrCountsEvenWhenBetweenVisibleRows() throws Exception {
        Event first = event(EventStatus.PUBLISHED);
        event(EventStatus.DRAFT);
        tx(() -> em.find(FamilyMember.class, member.getId()).setVisibility(GenealogyVisibility.RESTRICTED));
        event(EventStatus.PUBLISHED, START, null, member, null);
        tx(() -> em.find(Location.class, location.getId()).setVisibility(LocationVisibility.PRIVATE));
        event(EventStatus.PUBLISHED, START, null, null, location);
        Event last = event(EventStatus.CANCELLED);
        for (String query : List.of("", "&from=2026-11-15T09:00:00&to=2026-11-15T11:00:00")) {
            List<Long> found = new ArrayList<>();
            for (int page = 0; page < 3; page++) {
                JsonNode result = send(reader, "GET", base + "?size=1&page=" + page + query, null, 200);
                assertThat(result.at("/data/totalElements").longValue()).isEqualTo(2);
                found.addAll(ids(result));
            }
            assertThat(found).containsExactly(first.getId(), last.getId());
        }
        assertThat(ids(send(reader, "GET", range() + "&status=DRAFT", null, 200))).isEmpty();
    }

    @Test
    void typeStatusAndRangeUseIdenticalPredicatesForPageAndCount() throws Exception {
        Event memorial = event(EventStatus.PUBLISHED);
        tx(() -> em.find(Event.class, memorial.getId()).setType(EventType.MEMORIAL));
        event(EventStatus.PUBLISHED);
        event(EventStatus.CANCELLED);
        event(EventStatus.PUBLISHED, START.minusHours(2), null, null, null);
        JsonNode result = send(reader, "GET", range() + "&type=MEMORIAL&status=PUBLISHED&size=1", null, 200);
        assertThat(ids(result)).containsExactly(memorial.getId());
        assertThat(result.at("/data/totalElements").longValue()).isEqualTo(1);
        JsonNode empty = send(reader, "GET", range() + "&type=MEMORIAL&status=CANCELLED", null, 200);
        assertThat(ids(empty)).isEmpty();
        assertThat(empty.at("/data/totalElements").longValue()).isZero();
    }

    @Test
    void civilTimeSurvivesApiPersistenceAndRangeAcrossJvmTimezones() throws Exception {
        JsonNode created = send(owner, "POST", base, Map.of("name", "Synthetic civil time",
                "startTime", "2026-11-15T09:00:00", "endTime", "2026-11-15T11:00:00"), 201);
        long id = created.at("/data/id").longValue();
        send(owner, "POST", base + "/" + id + "/publish", Map.of("expectedVersion", 0), 200);
        JsonNode detail = send(reader, "GET", base + "/" + id, null, 200).path("data");
        assertThat(detail.path("startTime").asText()).isEqualTo("2026-11-15T09:00:00");
        assertThat(detail.path("endTime").asText()).isEqualTo("2026-11-15T11:00:00");
        assertThat(detail.path("timeZone").asText()).isEqualTo("Asia/Ho_Chi_Minh");
        Event saved = events.findById(id).orElseThrow();
        assertThat(saved.getStartTime()).isEqualTo(START);
        assertThat(saved.getEndTime()).isEqualTo(START.plusHours(2));
        assertThat(ids(send(reader, "GET", range(), null, 200))).containsExactly(id);
    }

    @Test
    void legacyMicrosecondPrecisionDoesNotRoundAcrossRangeBoundaries() throws Exception {
        event(EventStatus.PUBLISHED, START.minusNanos(1000), null, null, null);
        Event atFrom = event(EventStatus.PUBLISHED);
        Event afterFrom = event(EventStatus.PUBLISHED, START.plusNanos(1000), null, null, null);
        Event beforeTo = event(EventStatus.PUBLISHED, START.plusHours(2).minusNanos(1000), null, null, null);
        event(EventStatus.PUBLISHED, START.plusHours(2), null, null, null);
        event(EventStatus.PUBLISHED, START.minusHours(1), START, null, null);
        Event crossFrom = event(EventStatus.PUBLISHED, START.minusHours(1), START.plusNanos(1000), null, null);
        JsonNode result = send(reader, "GET", range(), null, 200);
        assertThat(ids(result)).containsExactly(crossFrom.getId(), atFrom.getId(), afterFrom.getId(), beforeTo.getId());
        assertThat(result.at("/data/totalElements").longValue()).isEqualTo(4);
    }

    private String range() {
        return base + "?from=2026-11-15T09:00:00&to=2026-11-15T11:00:00";
    }
}
