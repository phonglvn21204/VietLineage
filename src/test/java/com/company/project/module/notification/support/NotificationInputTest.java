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

    @Test
    void rejectsUnknownFieldsAndEveryUnsupportedNumberShape() throws Exception {
        assertThatThrownBy(() -> NotificationInput.object(null, java.util.Set.of("enabled"), 1))
                .isInstanceOf(NotificationException.class);
        assertThatThrownBy(() -> NotificationInput.object(mapper.readTree("[]"), java.util.Set.of(), 0))
                .isInstanceOf(NotificationException.class);
        assertThatThrownBy(() -> NotificationInput.object(mapper.readTree("{\"unknown\":1}"),
                java.util.Set.of("enabled"), 1)).isInstanceOf(NotificationException.class);
        for (String raw : new String[]{"null", "1.5", "-1", "9223372036854775808", "\"1\""}) {
            var body = mapper.readTree("{\"id\":" + raw + "}");
            assertThatThrownBy(() -> NotificationInput.number(body, "id"))
                    .as("id=%s", raw).isInstanceOf(NotificationException.class);
        }
        assertThat(NotificationInput.number(mapper.readTree("{\"id\":0}"), "id")).isZero();
    }

    @Test
    void booleanChannelAndNameUseExactTypesAndLengthBoundaries() throws Exception {
        assertThat(NotificationInput.enabled(mapper.readTree("{\"enabled\":false}"))).isFalse();
        assertThatThrownBy(() -> NotificationInput.enabled(mapper.readTree("{}")))
                .isInstanceOf(NotificationException.class);
        assertThatThrownBy(() -> NotificationInput.inApp(mapper.readTree("{\"channel\":1}")))
                .isInstanceOf(NotificationException.class);
        assertThat(NotificationInput.name(mapper.readTree("{\"name\":\"" + "A".repeat(255) + "\"}")))
                .hasSize(255);
        for (String raw : new String[]{"null", "\"" + "A".repeat(256) + "\"", "\"bad\\nname\""}) {
            var body = mapper.readTree("{\"name\":" + raw + "}");
            assertThatThrownBy(() -> NotificationInput.name(body))
                    .as("name=%s", raw).isInstanceOf(NotificationException.class);
        }
    }
}
