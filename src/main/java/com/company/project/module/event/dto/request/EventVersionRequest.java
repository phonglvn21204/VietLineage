package com.company.project.module.event.dto.request;

import com.company.project.module.event.support.EventJsonInput;
import com.company.project.module.event.support.EventValidation;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Set;

public record EventVersionRequest(long expectedVersion) {
    public EventVersionRequest {
        EventValidation.version(expectedVersion);
    }

    public static EventVersionRequest fromJson(JsonNode body) {
        EventJsonInput.object(body, Set.of("expectedVersion"), 1);
        return new EventVersionRequest(EventJsonInput.version(body));
    }
}
