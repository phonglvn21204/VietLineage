package com.company.project.module.notification.support;

import com.company.project.module.notification.exception.NotificationExceptionHandler;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationExceptionHandlerBoundaryTest {
    private final NotificationExceptionHandler handler = new NotificationExceptionHandler();

    @Test
    void databaseAndUnexpectedFailuresReturnTheSamePrivateServerResponse() {
        for (Exception failure : new Exception[]{
                new DataAccessResourceFailureException("database unavailable", new SQLException("detail", "08006")),
                new IllegalStateException("wrapped", new SQLException("detail", "55P03")),
                new IllegalStateException("unavailable")}) {
            var response = handler.failure(failure);
            assertThat(response.getStatusCode().value()).isEqualTo(500);
            assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
            assertThat(response.getBody().getMessage()).isEqualTo("Internal server error");
        }
    }
}
