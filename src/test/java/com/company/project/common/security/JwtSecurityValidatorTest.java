package com.company.project.common.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtSecurityValidatorTest {

    @Test
    void defaultSecret_rejected() {
        JwtSecurityValidator validator = new JwtSecurityValidator(
                "dev-only-local-secret-set-JWT_SECRET-in-production-0123456789");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void customSecret_accepted() {
        JwtSecurityValidator validator = new JwtSecurityValidator(
                "a-real-secret-from-env-with-at-least-32-chars");

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }
}

