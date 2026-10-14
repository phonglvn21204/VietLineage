package com.company.project.module.donation.support;

import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.exception.DonationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import java.util.Set;

@Component
public class DonationHttpInput {
    public void mutation(HttpHeaders headers, MultiValueMap<String, String> query) {
        noQuery(query);
        try {
            String type = headers.getFirst(HttpHeaders.CONTENT_TYPE);
            if (type == null || !MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(type))) {
                throw DonationException.unsupportedMediaType();
            }
        } catch (IllegalArgumentException ex) {
            throw DonationException.unsupportedMediaType();
        }
    }

    public String key(HttpHeaders headers) {
        var values = headers.get("Idempotency-Key");
        if (values == null || values.size() != 1 || !values.get(0).matches("[A-Za-z0-9._:-]{1,128}")) {
            throw DonationException.invalidRequest();
        }
        return values.get(0);
    }

    public void noQuery(MultiValueMap<String, String> query) {
        DonationListRequest.requireParameters(query, Set.of());
    }
}
