package com.company.project.module.website.model;

import java.time.Instant;

public record LocalGrantReview(Instant codeIssuedAt, Instant codeExpiresAt, Integer maxUses,
        Instant grantIssuedAt, Instant grantExpiresAt) {
}
