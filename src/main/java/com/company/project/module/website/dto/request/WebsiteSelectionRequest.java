package com.company.project.module.website.dto.request;

import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.support.WebsiteInput;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public record WebsiteSelectionRequest(long version, List<Long> treeIds, List<Long> eventIds, List<Long> albumIds,
        List<Long> guestEventIds, List<Long> guestAlbumIds, List<Long> guestTreeIds) {
    public static WebsiteSelectionRequest parse(String raw) {
        JsonNode body = WebsiteInput.parse(raw, Set.of("version", "treeIds", "eventIds", "albumIds", "guestEventIds", "guestAlbumIds", "guestTreeIds"));
        return new WebsiteSelectionRequest(WebsiteInput.version(body), ids(body, "treeIds"),
                ids(body, "eventIds"), ids(body, "albumIds"), ids(body, "guestEventIds"), ids(body, "guestAlbumIds"), ids(body, "guestTreeIds"));
    }

    private static List<Long> ids(JsonNode body, String field) {
        JsonNode values = body.get(field);
        if (values == null && field.startsWith("guest")) return List.of();
        if (values == null || !values.isArray() || values.size() > 30) {
            throw WebsiteException.invalid();
        }
        List<Long> ids = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (JsonNode value : values) {
            if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() <= 0
                    || !seen.add(value.longValue())) {
                throw WebsiteException.invalid();
            }
            ids.add(value.longValue());
        }
        return List.copyOf(ids);
    }
}
