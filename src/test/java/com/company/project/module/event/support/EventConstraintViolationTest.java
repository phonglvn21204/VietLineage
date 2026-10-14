package com.company.project.module.event.support;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

class EventConstraintViolationTest {
    @ParameterizedTest
    @ValueSource(strings = {"fkelftp4x6uecyry3nbjg8wv3rn", "fkfmuc0iur9gdu3nnlxjmslbito", "fkh1op3uneorrw24lyv4eya6mg3",
            "fk_campaign_event", "fk_campaign_event_scope"})
    void onlyKnownInboundForeignKeysAreDeleteDependencies(String name) {
        assertThat(EventConstraintViolation.deleteDependency(error(name, "23503"))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"23505", "23502", "23514", "08006"})
    void otherSqlStatesAreNotDependencyConflict(String state) {
        assertThat(EventConstraintViolation.deleteDependency(error("fkelftp4x6uecyry3nbjg8wv3rn", state))).isFalse();
        assertThat(EventConstraintViolation.deleteDependency(error("fk_campaign_event", state))).isFalse();
        assertThat(EventConstraintViolation.deleteDependency(error("fk_campaign_event_scope", state))).isFalse();
    }

    @Test
    void unrelatedOrUnidentifiedForeignKeyIsNotDependencyConflict() {
        assertThat(EventConstraintViolation.deleteDependency(error("some_other_event_fk", "23503"))).isFalse();
        assertThat(EventConstraintViolation.deleteDependency(error(null, "23503"))).isFalse();
        assertThat(EventConstraintViolation.deleteDependency(error("other_fk: fkelftp4x6uecyry3nbjg8wv3rn", "23503"))).isFalse();
        assertThat(EventConstraintViolation.deleteDependency(error("\"fkelftp4x6uecyry3nbjg8wv3rn: invented metadata", "23503"))).isFalse();
        assertThat(EventConstraintViolation.deleteDependency(new IllegalStateException("event_media"))).isFalse();
    }

    private RuntimeException error(String name, String state) {
        SQLException sql = new SQLException("Synthetic database failure", state);
        return new DataIntegrityViolationException("Synthetic outer failure",
                new ConstraintViolationException("Synthetic constraint failure", sql, name));
    }
}
