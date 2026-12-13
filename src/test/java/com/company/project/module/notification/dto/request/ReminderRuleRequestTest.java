package com.company.project.module.notification.dto.request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.notification.exception.NotificationException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class ReminderRuleRequestTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void parsesCreateAndUpdateWithStrictAllowLists() throws Exception {
        var create = ReminderRuleRequest.fromJson(mapper.readTree(
                "{\"name\":\"Reminder\",\"triggerBeforeMinutes\":30,\"channel\":\"IN_APP\",\"enabled\":true,\"expectedEventVersion\":2}"), false);
        assertThat(create.name()).isEqualTo("Reminder");
        assertThat(create.expectedVersion()).isNull();
        var update = ReminderRuleRequest.fromJson(mapper.readTree(
                "{\"name\":\"Reminder\",\"triggerBeforeMinutes\":30,\"channel\":\"IN_APP\",\"enabled\":false,\"expectedEventVersion\":2,\"expectedVersion\":4}"), true);
        assertThat(update.enabled()).isFalse();
        assertThat(update.expectedVersion()).isEqualTo(4L);
    }

    @Test
    void rejectsUnsupportedLeadOrExtraUpdateFieldOnCreate() throws Exception {
        var tooLate = mapper.readTree(
                "{\"name\":\"Reminder\",\"triggerBeforeMinutes\":43201,\"channel\":\"IN_APP\",\"enabled\":true,\"expectedEventVersion\":2}");
        assertThatThrownBy(() -> ReminderRuleRequest.fromJson(tooLate, false)).isInstanceOf(NotificationException.class);
        var unexpected = mapper.readTree(
                "{\"name\":\"Reminder\",\"triggerBeforeMinutes\":30,\"channel\":\"IN_APP\",\"enabled\":true,\"expectedEventVersion\":2,\"expectedVersion\":4}");
        assertThatThrownBy(() -> ReminderRuleRequest.fromJson(unexpected, false)).isInstanceOf(NotificationException.class);
    }
}
