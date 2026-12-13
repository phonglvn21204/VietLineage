package com.company.project.module.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.notification.exception.NotificationException;
import com.company.project.module.notification.support.NotificationInput;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import org.junit.jupiter.api.Test;

class NotificationInputDecisionBoundaryTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void objectRequiresExactShapeAndAllowlistedFields() throws Exception {
        assertInvalid(() -> NotificationInput.object(null, Set.of("x"), 1));
        var array = json.readTree("[]");
        var emptyObject = json.readTree("{}");
        var unknownField = json.readTree("{\"y\":1}");
        assertInvalid(() -> NotificationInput.object(array, Set.of("x"), 1));
        assertInvalid(() -> NotificationInput.object(emptyObject, Set.of("x"), 1));
        assertInvalid(() -> NotificationInput.object(unknownField, Set.of("x"), 1));
        NotificationInput.object(json.readTree("{\"x\":1}"), Set.of("x"), 1);
    }

    @Test
    void numberRequiresNonnegativeIntegralLong() throws Exception {
        assertThat(NotificationInput.number(json.createObjectNode().put("id", 0), "id")).isZero();
        assertInvalid(() -> NotificationInput.number(json.createObjectNode(), "id"));
        assertInvalid(() -> NotificationInput.number(json.createObjectNode().put("id", 1.5), "id"));
        assertInvalid(() -> NotificationInput.number(json.createObjectNode().put("id", -1), "id"));
        var overflow = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree("{\"id\":9223372036854775808}");
        assertInvalid(() -> NotificationInput.number(overflow, "id"));
    }

    @Test
    void enabledRequiresBoolean() {
        assertThat(NotificationInput.enabled(json.createObjectNode().put("enabled", true))).isTrue();
        assertThat(NotificationInput.enabled(json.createObjectNode().put("enabled", false))).isFalse();
        assertInvalid(() -> NotificationInput.enabled(json.createObjectNode()));
        assertInvalid(() -> NotificationInput.enabled(json.createObjectNode().put("enabled", "true")));
    }

    @Test
    void inAppRejectsMissingWrongTypeAndUnsupportedChannel() {
        NotificationInput.inApp(json.createObjectNode().put("channel", "IN_APP"));
        assertInvalid(() -> NotificationInput.inApp(json.createObjectNode()));
        assertInvalid(() -> NotificationInput.inApp(json.createObjectNode().put("channel", 1)));
        assertThatThrownBy(() -> NotificationInput.inApp(json.createObjectNode().put("channel", "EMAIL")))
                .isInstanceOf(NotificationException.class);
    }

    @Test
    void nameTrimsAndRejectsMissingWrongBlankOversizeAndControl() {
        assertThat(NotificationInput.name(json.createObjectNode().put("name", "  family  "))).isEqualTo("family");
        assertInvalid(() -> NotificationInput.name(json.createObjectNode()));
        assertInvalid(() -> NotificationInput.name(json.createObjectNode().put("name", 1)));
        assertInvalid(() -> NotificationInput.name(json.createObjectNode().put("name", " ")));
        assertInvalid(() -> NotificationInput.name(json.createObjectNode().put("name", "x".repeat(256))));
        assertInvalid(() -> NotificationInput.name(json.createObjectNode().put("name", "a\nb")));
    }

    private void assertInvalid(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(NotificationException.class);
    }
}
