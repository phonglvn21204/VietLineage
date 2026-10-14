package com.company.project.module.website.dto.request;

import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.support.WebsiteInput;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;

public record WebsiteCommandRequest(long version, boolean audienceDisclosureAcknowledged) {
    public WebsiteCommandRequest {
        if (version < 0) {
            throw WebsiteException.invalid();
        }
    }

    public static WebsiteCommandRequest parse(String raw, boolean publish) {
        JsonNode body = WebsiteInput.parse(raw, publish
                ? Set.of("version", "acknowledgeAudienceDisclosure") : Set.of("version"));
        if (publish && (!body.path("acknowledgeAudienceDisclosure").isBoolean()
                || !body.path("acknowledgeAudienceDisclosure").booleanValue())) {
            throw WebsiteException.invalid();
        }
        return new WebsiteCommandRequest(WebsiteInput.version(body), publish);
    }
}
