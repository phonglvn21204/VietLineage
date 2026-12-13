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

    @Test
    void statusCommandRequiresExactlyTwoUniqueTextFieldsWithinBounds() {
        for (String status : new String[]{"ACTIVE", "INACTIVE", "PENDING", "BANNED"}) {
            assertThat(AdminUserInput.status("{\"status\":\"" + status
                    + "\",\"reasonCode\":\"ADMIN_REVIEW\"}").status()).isEqualTo(status);
        }
        for (String raw : new String[]{null, "", "   ", "[]", "null", "{}", "{\"status\":\"ACTIVE\",\"reasonCode\":\"X\",\"extra\":1}",
                "{\"status\":\"ACTIVE\",\"status\":\"BANNED\",\"reasonCode\":\"X\"}",
                "{\"status\":5,\"reasonCode\":\"X\"}",
                "{\"status\":\" \",\"reasonCode\":\"X\"}",
                "{\"status\":\"ACTIVE\",\"reasonCode\":null}",
                "{\"status\":\"ACTIVE\",\"reasonCode\":\"X\"}" + " ".repeat(2048),
                "{\"status\":\"ACTIVE\",\"reasonCode\":\"" + "A".repeat(81) + "\"}"}) {
            assertThatThrownBy(() -> AdminUserInput.status(raw)).isInstanceOf(ValidationException.class);
        }
    }

    @Test
    void contentTypePagingAndSearchBoundaries() {
        for (String type : new String[]{null, "invalid media type", "application/xml"}) {
            assertThatThrownBy(() -> AdminUserInput.contentType(type)).isInstanceOf(ValidationException.class);
        }
        for (int[] page : new int[][]{{-1, 1}, {0, 0}, {0, 101}, {1001, 100}}) {
            assertThatThrownBy(() -> AdminUserInput.page(page[0], page[1])).isInstanceOf(ValidationException.class);
        }
        AdminUserInput.page(1000, 100);
        assertThat(AdminUserInput.searchEmail("a".repeat(255))).hasSize(255);
    }
}
