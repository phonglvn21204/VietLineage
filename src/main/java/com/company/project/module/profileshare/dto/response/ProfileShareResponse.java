package com.company.project.module.profileshare.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.Set;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record ProfileShareResponse(Long version, boolean active, Set<String> fields,
        Instant expiresAt, String sharePath) {}
