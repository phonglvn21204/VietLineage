package com.company.project.module.donation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("postgres-concurrency")
class SandboxPaymentPostgresIntegrationTest extends SandboxPaymentIntegrationTest {
    @BeforeEach
    void ownedDatabase() {
        assertThat(jdbc.queryForObject("select current_database()", String.class)).isEqualTo("event_finance_native");
        assertThat(jdbc.queryForObject("select current_user", String.class)).isEqualTo("sepay_test");
        assertThat(jdbc.queryForObject("select current_setting('server_version_num')::integer", Integer.class))
                .isBetween(160000, 169999);
    }

    @Test
    void concurrentSameCommandMakesOneProviderPost() throws Exception {
        var d = ready();
        var body = body(d);
        String key = UUID.randomUUID().toString();
        when(client.simulateSandboxCredit(anyString(), any(), anyString())).thenReturn("native-credit");
        var barrier = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> { barrier.await(10, TimeUnit.SECONDS); return api(reader, "POST", path(d), body, key, 200); });
            var second = pool.submit(() -> { barrier.await(10, TimeUnit.SECONDS); return api(reader, "POST", path(d), body, key, 200); });
            assertThat(first.get(30, TimeUnit.SECONDS).path("id").asLong()).isEqualTo(second.get(30, TimeUnit.SECONDS).path("id").asLong());
        } finally {
            pool.shutdownNow();
        }
        verify(client, times(1)).simulateSandboxCredit(anyString(), any(), anyString());
        assertThat(jdbc.queryForObject("select count(*) from donation_sandbox_payments where donation_id=?", Integer.class, d.path("id").asLong())).isEqualTo(1);
    }

    @Test
    void nativeGuardsRetainSnapshotAndTerminalState() throws Exception {
        var d = ready();
        when(client.simulateSandboxCredit(anyString(), any(), anyString())).thenReturn("native-credit");
        long id = api(reader, "POST", path(d), body(d), 200).path("id").asLong();
        rejected("update donation_sandbox_payments set sender_account_number='999999',version=version+1 where id=?", id);
        rejected("update donation_sandbox_payments set status='SUBMITTING',provider_transaction_id=null,version=version+1 where id=?", id);
        rejected("delete from donation_sandbox_payments where id=?", id);
        assertThat(current(d).path("confirmedAmount").asInt()).isZero();
    }

    private void rejected(String sql, long id) {
        Throwable failure = catchThrowable(() -> jdbc.update(sql, id));
        assertThat(failure).isNotNull();
        while (failure != null && !(failure instanceof SQLException)) { failure = failure.getCause(); }
        assertThat(failure).isInstanceOf(SQLException.class);
        assertThat(((SQLException) failure).getSQLState()).isEqualTo("23514");
    }
}
