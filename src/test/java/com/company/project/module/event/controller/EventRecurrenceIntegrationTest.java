package com.company.project.module.event.controller;

import com.company.project.common.time.BusinessTime;
import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.event.enums.EventStatus;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;

class EventRecurrenceIntegrationTest extends EventIntegrationFixture {
    @Test
    void createsDistinctDraftsExtendsWithVersionAndStopsWithoutDeletingHistory() throws Exception {
        String path = "/api/v1/clans/" + clan.getId() + "/event-recurrences";
        var start = BusinessTime.nowVietnam().toLocalDate().plusDays(1);
        var body = Map.of("event", Map.of("name", "Synthetic weekly", "type", "CLAN_MEETING",
                "startTime", start + "T08:00:00"), "pattern", "WEEKLY", "interval", 1,
                "endCondition", "AFTER_COUNT", "maxOccurrences", 4, "through", start.plusWeeks(1).toString());
        send(reader, "POST", path + "/preview", body, 403);
        var preview = send(owner, "POST", path + "/preview", body, 200).path("data");
        assertThat(preview.path("slots")).hasSize(2);
        var result = send(owner, "POST", path, body, 200).path("data");
        long id = result.at("/series/id").longValue();
        long version = result.at("/series/version").longValue();
        long firstId = result.at("/eventIds/0").longValue();
        long secondId = result.at("/eventIds/1").longValue();
        assertThat(firstId).isPositive().isNotEqualTo(secondId);
        assertThat(events.findById(firstId).orElseThrow().getStatus()).isEqualTo(EventStatus.DRAFT);
        assertThat(events.countDonations(firstId)).isZero();
        assertThat(events.countNotificationRules(firstId)).isZero();
        send(reader, "GET", base + "/" + firstId, null, 404);
        var extended = send(owner, "POST", path + "/" + id + "/generate",
                Map.of("expectedVersion", version, "through", start.plusWeeks(5).toString()), 200).path("data");
        assertThat(extended.path("eventIds")).hasSize(2);
        assertThat(extended.at("/series/generatedCount").intValue()).isEqualTo(4);
        send(owner, "POST", path + "/" + id + "/generate",
                Map.of("expectedVersion", version, "through", start.plusWeeks(5).toString()), 409);
        var edited = send(owner, "POST", path + "/" + id + "/edit-future",
                Map.of("expectedVersion", extended.at("/series/version").longValue(),
                        "name", "Synthetic edited weekly", "time", "09:00:00", "durationMinutes", 60), 200).path("data");
        assertThat(edited.path("updatedDrafts").intValue()).isEqualTo(4);
        assertThat(events.findById(firstId).orElseThrow().getName()).isEqualTo("Synthetic edited weekly");
        assertThat(events.findById(firstId).orElseThrow().getStartTime().getHour()).isEqualTo(9);
        var stopped = send(owner, "POST", path + "/" + id + "/stop",
                Map.of("expectedVersion", edited.at("/series/version").longValue()), 200).path("data");
        assertThat(stopped.path("status").asText()).isEqualTo("STOPPED");
        send(owner, "POST", path + "/" + id + "/generate",
                Map.of("expectedVersion", stopped.path("version").longValue(),
                        "through", start.plusWeeks(6).toString()), 409);
        assertThat(events.existsById(firstId)).isTrue();
        assertThat(events.existsById(secondId)).isTrue();
    }
}
