package com.company.project.module.moderation;

import com.company.project.module.moderation.exception.ReportExceptionHandler;
import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;

class ReportExceptionHandlerBoundaryTest {
    private final ReportExceptionHandler handler = new ReportExceptionHandler();

    @Test
    void mapsOnlyRecognizedDatabaseConstraintsToPublicConflicts() {
        assertError("REPORT_REQUEST_REUSED", "23505", "uk_report_request", 409);
        assertError("REPORT_ALREADY_OPEN", "23505", "uk_report_open", 409);
        assertError("REPORT_TARGET_UNAVAILABLE", "23503", "fk_report_live_post", 409);
        assertError("REPORT_INTERNAL_ERROR", "23505", "unknown_constraint", 500);
    }

    private void assertError(String code, String state, String name, int status) {
        var sql = new SQLException("synthetic", state);
        var constraint = new ConstraintViolationException("synthetic", sql, name);
        var response = handler.integrity(new DataIntegrityViolationException("synthetic", constraint));
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getErrorCode()).isEqualTo(code);
    }
}
