package com.company.project.module.event.dto.request;

import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.support.EventJsonInput;
import com.company.project.module.storage.support.ImageUploadPolicy;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Set;

public record EventMediaUploadRequest(String contentType, long fileSize, long expectedVersion) {
    public static EventMediaUploadRequest fromJson(JsonNode body) {
        EventJsonInput.object(body, Set.of("contentType", "fileSize", "expectedVersion"), 3);
        String mime = EventJsonInput.text(body, "contentType");
        ImageUploadPolicy.extension(mime);
        JsonNode size = body.get("fileSize");
        if (size == null || !size.isIntegralNumber() || !size.canConvertToLong()) {
            throw EventException.invalidRequest();
        }
        ImageUploadPolicy.size(size.longValue());
        return new EventMediaUploadRequest(mime, size.longValue(), EventJsonInput.version(body));
    }
}
