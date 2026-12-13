package com.company.project.module.notification.dto.request;

import com.company.project.module.notification.exception.NotificationException;
import com.company.project.module.notification.support.NotificationInput;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;

public record EventAnnouncementRequest(long expectedEventVersion, String idempotencyKey) {
    public static EventAnnouncementRequest fromJson(JsonNode body) {
        NotificationInput.object(body, Set.of("expectedEventVersion", "idempotencyKey"), 2);
        JsonNode key = body.get("idempotencyKey");
        if (key == null || !key.isTextual() || !key.textValue().matches("[A-Za-z0-9_-]{8,100}")) {
            throw NotificationException.invalidRequest();
        }
        return new EventAnnouncementRequest(NotificationInput.number(body, "expectedEventVersion"), key.textValue());
    }
}
