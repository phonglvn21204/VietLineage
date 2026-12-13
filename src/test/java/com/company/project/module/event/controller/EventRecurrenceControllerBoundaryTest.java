package com.company.project.module.event.controller;

import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.service.EventRecurrenceService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class EventRecurrenceControllerBoundaryTest {
    private final EventRecurrenceService service = mock(EventRecurrenceService.class);
    private final EventRecurrenceController controller = new EventRecurrenceController(service);
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void futureEditRequiresExactWholeSecondTimeAndIntegerDuration() throws Exception {
        for (String body : new String[]{
                "{\"expectedVersion\":0,\"name\":\"Event\",\"description\":\"Desc\",\"time\":null}",
                "{\"expectedVersion\":0,\"name\":\"Event\",\"description\":\"Desc\",\"time\":\"09:30\"}",
                "{\"expectedVersion\":0,\"name\":\"Event\",\"description\":\"Desc\",\"time\":\"25:30:00\"}",
                "{\"expectedVersion\":0,\"name\":\"Event\",\"description\":\"Desc\",\"time\":\"09:30:00\",\"durationMinutes\":\"60\"}",
                "{\"expectedVersion\":0,\"name\":\"Event\",\"description\":\"Desc\",\"time\":\"09:30:00\",\"durationMinutes\":2147483648}",
                "{\"expectedVersion\":0,\"name\":\"Event\",\"description\":\"Desc\",\"time\":\"09:30:00\",\"durationMinutes\":1.5}"}) {
            assertThatThrownBy(() -> controller.editFuture(1L, 2L, 3L, json.readTree(body)))
                    .isInstanceOf(EventException.class);
        }
        verifyNoInteractions(service);
    }

    @Test
    void futureEditPassesValidatedTimeAndOptionalDurationToService() throws Exception {
        controller.editFuture(1L, 2L, 3L, json.readTree(
                "{\"expectedVersion\":4,\"name\":\"Event\",\"description\":\"Desc\",\"time\":\"09:30:00\"}"));
        verify(service).editFuture(1L, 2L, 3L, 4L, "Event", "Desc", LocalTime.of(9, 30), null);
        controller.editFuture(1L, 2L, 3L, json.readTree(
                "{\"expectedVersion\":5,\"name\":\"Event\",\"description\":\"Desc\",\"time\":\"10:30:00\",\"durationMinutes\":60}"));
        verify(service).editFuture(1L, 2L, 3L, 5L, "Event", "Desc", LocalTime.of(10, 30), 60);
    }
}
