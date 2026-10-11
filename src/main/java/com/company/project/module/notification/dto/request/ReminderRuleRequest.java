package com.company.project.module.notification.dto.request;

import com.company.project.module.notification.exception.NotificationException;
import com.company.project.module.notification.support.NotificationInput;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Set;

public record ReminderRuleRequest(String name, int triggerBeforeMinutes, boolean enabled,
        long expectedEventVersion, Long expectedVersion) {
    public static ReminderRuleRequest fromJson(JsonNode body, boolean update) {
        Set<String> allowed = update
                ? Set.of("name", "triggerBeforeMinutes", "channel", "enabled", "expectedEventVersion", "expectedVersion")
                : Set.of("name", "triggerBeforeMinutes", "channel", "enabled", "expectedEventVersion");
        NotificationInput.object(body, allowed, allowed.size());
        NotificationInput.inApp(body);
        long minutes = NotificationInput.number(body, "triggerBeforeMinutes");
        if (minutes > 43200) {
            throw NotificationException.invalidRequest();
        }
        return new ReminderRuleRequest(NotificationInput.name(body), (int) minutes, NotificationInput.enabled(body),
                NotificationInput.number(body, "expectedEventVersion"),
                update ? NotificationInput.number(body, "expectedVersion") : null);
    }
}
