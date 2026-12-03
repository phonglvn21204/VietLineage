package com.company.project.module.user.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.common.exception.ValidationException;
import org.junit.jupiter.api.Test;

class AdminUserInputTest {
    @Test
    void parsesStatusAndOptionalSearch() {
        var command = AdminUserInput.status("{\"status\":\"ACTIVE\",\"reasonCode\":\"RESTORE_USER\"}");
        assertThat(command.status()).isEqualTo("ACTIVE");
        assertThat(command.reasonCode()).isEqualTo("RESTORE_USER");
        AdminUserInput.contentType("application/json; charset=utf-8");
        AdminUserInput.page(10, 20);
        assertThat(AdminUserInput.searchEmail(null)).isNull();
        assertThat(AdminUserInput.searchEmail("user@example.com")).isEqualTo("user@example.com");
    }

    @Test
    void rejectsInvalidStatusPayloadHeadersPagingAndSearch() {
        assertThatThrownBy(() -> AdminUserInput.status("{\"status\":\"UNKNOWN\",\"reasonCode\":\"X\"}"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> AdminUserInput.status("{\"status\":\"ACTIVE\"}"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> AdminUserInput.status("{\"status\":\"ACTIVE\",\"reasonCode\":\"bad\"}"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> AdminUserInput.status("{\"status\":\"ACTIVE\",\"reasonCode\":\"X\"} trailing"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> AdminUserInput.contentType("text/plain"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> AdminUserInput.page(0, 101)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> AdminUserInput.searchEmail(" ")).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> AdminUserInput.searchEmail("a".repeat(256)))
                .isInstanceOf(ValidationException.class);
    }
}
