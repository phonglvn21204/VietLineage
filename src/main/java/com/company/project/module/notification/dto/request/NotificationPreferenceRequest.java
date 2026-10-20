package com.company.project.module.notification.dto.request;

import com.company.project.module.notification.support.NotificationInput;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Set;

public record NotificationPreferenceRequest(boolean enabled) {
    public static NotificationPreferenceRequest fromJson(JsonNode body) {
        NotificationInput.object(body, Set.of("channel", "enabled"), 2);
        NotificationInput.inApp(body);
        return new NotificationPreferenceRequest(NotificationInput.enabled(body));
    }
}
