package com.company.project.module.notification.dto.request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.notification.exception.NotificationException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class EventAnnouncementRequestTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void acceptsVersionAndIdempotencyKey() throws Exception {
        var request = EventAnnouncementRequest.fromJson(mapper.readTree(
                "{\"expectedEventVersion\":4,\"idempotencyKey\":\"event_1234\"}"));
        assertThat(request.expectedEventVersion()).isEqualTo(4);
        assertThat(request.idempotencyKey()).isEqualTo("event_1234");
    }

    @Test
    void rejectsMissingInvalidAndUnknownRequestFields() throws Exception {
        for (String raw : new String[] {"{}", "{\"expectedEventVersion\":0}",
                "{\"expectedEventVersion\":0,\"idempotencyKey\":1}",
                "{\"expectedEventVersion\":0,\"idempotencyKey\":\"short\"}",
                "{\"expectedEventVersion\":0,\"idempotencyKey\":\"bad key 123\"}",
                "{\"expectedEventVersion\":0,\"idempotencyKey\":\"abcdefgh\",\"other\":1}"}) {
            assertThatThrownBy(() -> EventAnnouncementRequest.fromJson(mapper.readTree(raw)))
                    .as("raw=%s", raw).isInstanceOf(NotificationException.class);
        }
    }
}
