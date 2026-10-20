package com.company.project.module.moderation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

class ReportPagingSnapshotIntegrationTest extends ReportIntegrationFixture {
    @SpyBean private PlatformTransactionManager manager;

    @Test
    void statusFilteredPageKeepsReceiptMetadataFromSelectionSnapshotAcrossConcurrentReviewCommit() throws Exception {
        pageSnapshotRace(manager, false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"40001-once", "40001-always", "23514"})
    void onlyReadSerializationFailureIsRetriedAndRetryIsBounded(String fault) throws Exception {
        long id = submit();
        AtomicInteger commits = new AtomicInteger();
        doAnswer(invocation -> {
            boolean pageTransaction = metadataPageTransaction();
            invocation.callRealMethod();
            TransactionStatus status = invocation.getArgument(0);
            if (pageTransaction && status.isNewTransaction()) {
                int count = commits.incrementAndGet();
                if (!fault.endsWith("once") || count == 1) {
                    // The real read transaction has ended before simulating its failure result.
                    throw new IllegalStateException("SYNTHETIC-SENSITIVE-READ-FAILURE",
                            new SQLException("SYNTHETIC-SENSITIVE-SQL", fault.startsWith("40001") ? "40001" : "23514"));
                }
            }
            return null;
        }).when(manager).commit(any(TransactionStatus.class));
        if (fault.endsWith("once")) {
            send(reader, "GET", "/api/v1/reports/me", null, 200);
        } else {
            error(reader, "GET", "/api/v1/reports/me", null, fault.startsWith("40001") ? 503 : 500,
                    fault.startsWith("40001") ? "REPORT_STORE_UNAVAILABLE" : "REPORT_INTERNAL_ERROR");
        }
        assertThat(commits.get()).isEqualTo(fault.startsWith("40001") ? 2 : 1);
        assertThat(report(id).getVersion()).isZero();
        assertThat(history(id)).hasSize(1);
    }
}
