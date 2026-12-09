package com.company.project.module.familytree.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import java.sql.SQLException;

@ExtendWith(OutputCaptureExtension.class)
class GenealogyExceptionHandlerTest {
    private final GenealogyExceptionHandler handler = new GenealogyExceptionHandler();

    @Test
    void rawJpaFlushConflictDoesNotLogSqlOrPrivateValues(CapturedOutput output) {
        var response =
                handler.persistenceFailure(
                        new jakarta.persistence.PersistenceException(
                                "private SQL wrapper",
                                new SQLException(
                                        "Failing row: Tên kín, private document URL", "23514")));
        assertThat(response.getStatusCode().value()).isEqualTo(409);
        assertThat(response.getBody().getErrorCode()).isEqualTo("GENEALOGY_CONFLICT");
        assertThat(output.getAll())
                .doesNotContain("Tên kín", "private document URL", "private SQL wrapper");
    }

    @Test
    void moduleBusinessFailureRetainsStatusAndCodeWithoutLoggingItsMessage(CapturedOutput output) {
        var response =
                handler.business(
                        new GenealogyException("VERSION_CONFLICT", "Tên kín", HttpStatus.CONFLICT));
        assertThat(response.getStatusCode().value()).isEqualTo(409);
        assertThat(response.getBody().getErrorCode()).isEqualTo("VERSION_CONFLICT");
        assertThat(response.getBody().getMessage()).isEqualTo("Tên kín");
        assertThat(output.getAll()).contains("code=VERSION_CONFLICT").doesNotContain("Tên kín");
    }

    @Test
    void knownConstraintNamesAreCaseInsensitiveAndDoNotExposePrivateValues(CapturedOutput output) {
        var response =
                handler.constraint(
                        new DataIntegrityViolationException(
                                "private wrapper",
                                new SQLException(
                                        "UK_MEMBER_NAME_VALUE; failing alias: Tên kín", "23505")));
        assertThat(response.getStatusCode().value()).isEqualTo(409);
        assertThat(response.getBody().getErrorCode()).isEqualTo("GENEALOGY_CONFLICT");
        assertThat(response.getBody().getMessage()).doesNotContain("Tên kín");
        assertThat(output.getAll()).doesNotContain("Tên kín", "private wrapper");
    }

    @Test
    void unexpectedDatabaseFailureKeeps500AndLogsOnlyMetadata(CapturedOutput output) {
        var response =
                handler.constraint(
                        new DataIntegrityViolationException(
                                "private wrapper",
                                new SQLException(
                                        "Failing row: Tên kín, private document URL", "23502")));
        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody().getMessage()).isEqualTo("Internal server error");
        assertThat(output.getAll())
                .contains("SQLState=23502")
                .doesNotContain("Tên kín", "private document URL", "private wrapper");
    }
}
