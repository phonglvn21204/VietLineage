package com.company.project.module.notification.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.notification.exception.NotificationException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class NotificationInputTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void readsNotificationFields() throws Exception {
        var body = mapper.readTree("{\"enabled\":true,\"channel\":\"IN_APP\",\"id\":7,\"name\":\"  Reminder  \"}");
        NotificationInput.object(body, java.util.Set.of("enabled", "channel", "id", "name"), 4);
        assertThat(NotificationInput.enabled(body)).isTrue();
        assertThatCode(() -> NotificationInput.inApp(body)).doesNotThrowAnyException();
        assertThat(NotificationInput.number(body, "id")).isEqualTo(7);
        assertThat(NotificationInput.name(body)).isEqualTo("Reminder");
    }

    @Test
    void rejectsInvalidShapesNumbersChannelsAndNames() throws Exception {
        var body = mapper.readTree("{\"enabled\":true}");
        assertThatThrownBy(() -> NotificationInput.object(body, java.util.Set.of("enabled"), 2))
                .isInstanceOf(NotificationException.class);
        assertThatThrownBy(() -> NotificationInput.number(body, "missing"))
                .isInstanceOf(NotificationException.class);
        assertThatThrownBy(() -> NotificationInput.enabled(mapper.readTree("{\"enabled\":1}")))
                .isInstanceOf(NotificationException.class);
        assertThatThrownBy(() -> NotificationInput.inApp(mapper.readTree("{\"channel\":\"EMAIL\"}")))
                .isInstanceOf(NotificationException.class);
        assertThatThrownBy(() -> NotificationInput.inApp(mapper.readTree("{}")))
                .isInstanceOf(NotificationException.class);
        assertThatThrownBy(() -> NotificationInput.name(mapper.readTree("{\"name\":\" \"}")))
                .isInstanceOf(NotificationException.class);
        assertThatThrownBy(() -> NotificationInput.name(mapper.readTree("{\"name\":1}")))
                .isInstanceOf(NotificationException.class);
    }
}
