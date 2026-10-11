package com.company.project.module.location.support;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class LocationConstraintViolationTest {
    private static final String FK = "fk7a9tiyl3gaugxrtjc2m97awui";

    @Test
    void exactNamedEventForeignKeyAndCorrectSqlstateAreRecognizedThroughCauseChain() {
        assertThat(LocationConstraintViolation.eventReference(error(FK, "23503"))).isTrue();
        assertThat(LocationConstraintViolation.eventReference(error(FK.toUpperCase(Locale.ROOT), "23503"))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"23505", "23502", "22001", "40001", "08006"})
    void unrelatedSqlstatesAreNeverConverted(String state) {
        assertThat(LocationConstraintViolation.eventReference(error(FK, state))).isFalse();
    }

    @Test
    void unknownConstraintNullNameAndNonVendorFormattedNameAreNotGuessed() {
        assertThat(LocationConstraintViolation.eventReference(error("unrelated", "23503"))).isFalse();
        assertThat(LocationConstraintViolation.eventReference(error(null, "23503"))).isFalse();
        assertThat(LocationConstraintViolation.eventReference(error("\"" + FK + ": events ...", "23503"))).isFalse();
    }

    @Test
    void messageMentioningTheForeignKeyDoesNotProveAConstraintViolation() {
        assertThat(LocationConstraintViolation.eventReference(new SQLException(FK, "23503"))).isFalse();
        assertThat(LocationConstraintViolation.eventReference(new RuntimeException(FK))).isFalse();
    }

    private Throwable error(String name, String state) {
        return new DataIntegrityViolationException("Synthetic", new ConstraintViolationException(
                "Synthetic", new SQLException("Synthetic", state), name));
    }
}
