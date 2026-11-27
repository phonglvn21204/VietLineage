package com.company.project.module.profileshare.dto.request;

import java.time.Instant;
import java.util.Set;

public record ProfileShareRequest(Set<String> fields, Instant expiresAt, Long expectedVersion,
        Long expectedMemberVersion, boolean consentConfirmed) {}
