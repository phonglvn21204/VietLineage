package com.company.project.module.website.dto.request;

import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.support.WebsiteInput;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Set;

public record CreateAccessCodeRequest(Instant expiresAt, int maxUses) {
    public CreateAccessCodeRequest {
        if (maxUses < 1 || maxUses > 1000 || expiresAt != null && expiresAt.getNano() % 1000 != 0) {
            throw WebsiteException.invalid();
        }
    }

    public static CreateAccessCodeRequest parse(String raw) {
        JsonNode body = WebsiteInput.parse(raw, Set.of("expiresAt", "maxUses"));
        JsonNode uses = body.get("maxUses");
        if (uses == null || !uses.isIntegralNumber() || !uses.canConvertToInt()) {
            throw WebsiteException.invalid();
        }
        try {
            return new CreateAccessCodeRequest(body.has("expiresAt") ? Instant.parse(WebsiteInput.text(body, "expiresAt", 40)) : null,
                    uses.intValue());
        } catch (DateTimeParseException ex) {
            throw WebsiteException.invalid();
        }
    }
}
