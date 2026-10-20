package com.company.project.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;

class DatabaseConstraintsTest {
    @ParameterizedTest
    @ValueSource(strings = {"23503", "23506"})
    void recognizesForeignKeyViolationThroughWrappedCause(String sqlState) {
        var exception = new DataIntegrityViolationException(
                "Delete failed", new IllegalStateException(new SQLException("Constraint", sqlState)));

        assertThat(DatabaseConstraints.isForeignKeyViolation(exception)).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"23505", "23502", "23514", "40001"})
    void doesNotMisclassifyOtherDatabaseFailures(String sqlState) {
        var exception = new DataIntegrityViolationException(
                "Write failed", new SQLException("Constraint", sqlState));

        assertThat(DatabaseConstraints.isForeignKeyViolation(exception)).isFalse();
    }

    @Test
    void doesNotInferForeignKeyViolationFromMessageOrMissingCause() {
        assertThat(DatabaseConstraints.isForeignKeyViolation(
                new DataIntegrityViolationException("23503"))).isFalse();
        assertThat(DatabaseConstraints.isForeignKeyViolation(
                new DataIntegrityViolationException("Write failed", new IllegalStateException("23506"))))
                .isFalse();
    }
}
