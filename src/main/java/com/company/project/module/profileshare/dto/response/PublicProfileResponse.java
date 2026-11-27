package com.company.project.module.profileshare.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import java.util.Map;

/** Explicit projection: no account, member, clan or tree identifiers. */
public record PublicProfileResponse(String kind, Map<String, Object> fields) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SharedDate(String calendar, String precision, String qualifier, Integer year,
            Integer month, Integer day, Boolean leapMonth, LocalDate rangeStart, LocalDate rangeEnd) {}
}
