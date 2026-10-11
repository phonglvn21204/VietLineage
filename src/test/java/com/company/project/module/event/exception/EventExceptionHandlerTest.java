package com.company.project.module.event.exception;

import com.company.project.common.exception.AccessDeniedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class EventExceptionHandlerTest {
    private final EventExceptionHandler handler = new EventExceptionHandler();

    @Test
    void unknownDatabaseFailureRemains500WithoutLeakingDetails(CapturedOutput output) {
        var response = handler.failure(new DataIntegrityViolationException("PRIVATE-SQL-MARKER",
                new SQLException("PRIVATE-SQL-MARKER", "23503")));
        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody().getStatus()).isEqualTo(500);
        assertThat(response.getBody().getErrorCode()).isNull();
        assertThat(response.getBody().getMessage()).isEqualTo("Internal server error");
        assertThat(output.getAll()).doesNotContain("PRIVATE-SQL-MARKER");
    }

    @Test
    void optimisticFailureHasEventVersionCode() {
        var response = handler.conflict(new OptimisticLockingFailureException("Synthetic stale write"));
        assertThat(response.getStatusCode().value()).isEqualTo(409);
        assertThat(response.getBody().getErrorCode()).isEqualTo("EVENT_VERSION_CONFLICT");
    }

    @Test
    void commonAuthorizationErrorKeepsCommonCodeAndNoStore() {
        var response = handler.business(new AccessDeniedException("Access denied"));
        assertThat(response.getStatusCode().value()).isEqualTo(403);
        assertThat(response.getBody().getErrorCode()).isEqualTo("ACCESS_DENIED");
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
    }
}
