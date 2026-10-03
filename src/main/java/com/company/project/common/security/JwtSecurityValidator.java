package com.company.project.common.security;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Fails postgres-profile startup when JWT still uses the dev-only default
 * secret, so production never silently runs with a publicly known key.
 */
@Component
@Profile("postgres")
public class JwtSecurityValidator {

    // ponytail: must stay identical to the default in application.yml
    private static final String DEV_DEFAULT_SECRET = "dev-only-local-secret-set-JWT_SECRET-in-production-0123456789";

    private final String secret;

    public JwtSecurityValidator(@Value("${app.jwt.secret}") String secret) {
        this.secret = secret;
    }

    @PostConstruct
    void validate() {
        if (secret == null || secret.isBlank() || DEV_DEFAULT_SECRET.equals(secret)) {
            throw new IllegalStateException("JWT_SECRET env must be set (min 32 chars) when running postgres profile");
        }
    }
}

