package com.company.project.module.donation;

import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.eventfinance.exception.EventFinanceExceptionHandler;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;

class EventFinanceExceptionHandlerTest {
    private final EventFinanceExceptionHandler handler = new EventFinanceExceptionHandler();

    @ParameterizedTest
    @ValueSource(
            strings = {
                "uk_finance_command_key",
                "PUBLIC.UK_FINANCE_COMMAND_KEY_INDEX_A ON PUBLIC.EVENT_FINANCE_COMMANDS(ACTOR_ID,"
                    + " IDEMPOTENCY_KEY)"
            })
    void knownPostgresAndH2UniqueNamesReturnConflict(String name) {
        assertThat(handler.integrity(error(name, "23505")).getStatusCode().value()).isEqualTo(409);
    }

    @ParameterizedTest
    @ValueSource(strings = {"uk_finance_command_key_evil", "other_uk_finance_command_key"})
    void unrelatedNamesAreNotReportedAsIdempotencyConflicts(String name) {
        assertThat(handler.integrity(error(name, "23505")).getStatusCode().value()).isEqualTo(500);
    }

    @Test
    void foreignKeyFailureIsSanitizedWithoutPretendingItIsADuplicate() {
        var response = handler.integrity(error("uk_finance_command_key", "23503"));
        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody().getMessage())
                .doesNotContain("private-marker", "select", "23503");
    }

    private DataIntegrityViolationException error(String name, String state) {
        return new DataIntegrityViolationException(
                "private-marker",
                new ConstraintViolationException(
                        "private-marker", new SQLException("private-marker", state), name));
    }
}
