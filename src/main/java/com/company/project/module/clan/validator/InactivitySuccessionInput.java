package com.company.project.module.clan.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.clan.dto.request.InactivitySuccessionRequest;
import com.company.project.module.clan.dto.request.InactivityConsentRequest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;

public final class InactivitySuccessionInput {
    private InactivitySuccessionInput() { }

    public static InactivitySuccessionRequest configuration(JsonNode body) {
        ClanHeritageInput.object(body, Set.of("expectedVersion", "inactiveDays", "graceDays", "candidateUserId"));
        return new InactivitySuccessionRequest(ClanHeritageInput.version(body), days(body, "inactiveDays"),
                days(body, "graceDays"), ClanHeritageInput.reference(body, "candidateUserId"));
    }

    public static InactivityConsentRequest consent(JsonNode body) {
        ClanHeritageInput.object(body, Set.of("expectedVersion", "accept"));
        if (!body.has("accept") || !body.get("accept").isBoolean()) {
            throw new BadRequestException("Explicit consent required");
        }
        return new InactivityConsentRequest(ClanHeritageInput.version(body), body.get("accept").booleanValue());
    }

    private static int days(JsonNode body, String name) {
        JsonNode value = body.get(name);
        if (value == null || !value.isIntegralNumber() || !value.canConvertToInt()
                || value.intValue() < 1 || value.intValue() > 36500) {
            throw new BadRequestException("Days must be a whole number between 1 and 36500");
        }
        return value.intValue();
    }
}
