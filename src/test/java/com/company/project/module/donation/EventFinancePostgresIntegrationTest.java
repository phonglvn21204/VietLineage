package com.company.project.module.donation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;

import com.company.project.module.donation.support.DonationAuthorization;
import com.fasterxml.jackson.databind.JsonNode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.mock.mockito.SpyBean;

import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@Tag("postgres-concurrency")
class EventFinancePostgresIntegrationTest extends EventFinanceIntegrationTest {
    @SpyBean private DonationAuthorization authority;
    private final Set<Integer> backendPids = ConcurrentHashMap.newKeySet();

    @BeforeEach
    void ownedDatabase() {
        assertThat(jdbc.queryForObject("select current_database()", String.class))
                .isEqualTo("event_finance_native");
        assertThat(jdbc.queryForObject("select current_user", String.class))
                .isEqualTo("sepay_test");
        assertThat(
                        jdbc.queryForObject(
                                "select current_setting('server_version_num')::integer",
                                Integer.class))
                .isBetween(160000, 169999);
        assertThat(
                        jdbc.queryForObject(
                                "select max(version::integer) from flyway_schema_history where"
                                    + " success",
                                Integer.class))
                .isEqualTo(42);
        backendPids.clear();
    }

    @Test
    void nativeGuardsProtectCashBudgetProofJournalAndAtomicCounterUpdates() throws Exception {
        startPlan("SANDBOX");
        JsonNode c = confirmCash(cash(100000, "native-" + UUID.randomUUID()));
        long id = c.path("id").asLong();
        rejected("23514", "update event_cash_contributions set amount=amount+1 where id=?", id);
        rejected(
                "23514",
                "update event_cash_contributions set refunded_amount=1,version=version+1 where"
                    + " id=?",
                id);
        rejected(
                "23514",
                "update event_finance_entries set amount=amount+1 where cash_contribution_id=?",
                id);
        rejected("23514", "delete from event_finance_entries where cash_contribution_id=?", id);
        rejected(
                "23514",
                "update event_finance_proof_uploads set mime='application/pdf' where"
                    + " cash_contribution_id=? and state='READY'",
                id);
        rejected(
                "23514",
                "update event_budget_items set"
                    + " unit_cost=unit_cost+1,planned_amount=quantity*(unit_cost+1) where"
                    + " plan_id=?",
                plan().path("id").asLong());
        assertThat(report().path("totalReceived").asInt()).isEqualTo(100000);
        assertThat(report().path("totalRefunded").asInt()).isZero();
    }

    @Test
    void unauditedAppendCannotCommitEvenWhenTheBudgetTotalWouldStayTheSame() throws Exception {
        startPlan("SANDBOX");
        JsonNode plan = plan();
        var sql = """
                insert into event_budget_items
                    (plan_id, sort_order, name, quantity, unit_cost, planned_amount, work_state,
                     version, created_at, updated_at)
                values (?, 2, 'Unlogged item', 1, 0, 0, 'TODO', 0, now(), now())
                """;
        rejected("23514", sql, plan.path("id").asLong());
        assertThat(plan().path("items")).isEqualTo(plan.path("items"));
    }

    @Test
    void confirmationWithoutMatchingImmutableEntryRollsBackAtCommit() throws Exception {
        startPlan("SANDBOX");
        JsonNode c = cash(10000, "unconfirmed-" + UUID.randomUUID());
        rejected(
                "23514",
                "update event_cash_contributions set state='CONFIRMED',confirmed_by_id="
                        + owner.getId()
                        + ",confirmed_at=now(),version=version+1 where id=?",
                c.path("id").asLong());
        assertThat(report().path("totalReceived").asInt()).isZero();
        assertThat(
                        api(
                                        owner,
                                        "GET",
                                        fp + "/cash-contributions/" + c.path("id").asLong(),
                                        null,
                                        200)
                                .path("state")
                                .asText())
                .isEqualTo("PENDING");
    }

    @Test
    void concurrentApprovalsUseTwoConnectionsAndCannotOverbookOneBudgetItem() throws Exception {
        startPlan("SANDBOX");
        confirmCash(cash(100000, "income-" + UUID.randomUUID()));
        JsonNode a = expenseAction(expense(40000, "CASH", 0), "SUBMIT");
        JsonNode b = expenseAction(expense(40000, "CASH", 0), "SUBMIT");
        race(
                () ->
                        finance(
                                        owner,
                                        "POST",
                                        fp + "/expenses/" + a.path("id").asLong() + "/actions",
                                        action(a, "APPROVE"),
                                        UUID.randomUUID().toString())
                                .status(),
                () ->
                        finance(
                                        owner,
                                        "POST",
                                        fp + "/expenses/" + b.path("id").asLong() + "/actions",
                                        action(b, "APPROVE"),
                                        UUID.randomUUID().toString())
                                .status());
        assertThat(report().path("cash").path("expenseReserved").asInt()).isEqualTo(40000);
        assertThat(report().path("cash").path("available").asInt()).isEqualTo(60000);
    }

    @Test
    void concurrentBankRefundAndExpenseApprovalCannotReserveTheSameMoney() throws Exception {
        createPlan("LIVE");
        planAction("APPROVE", 200);
        JsonNode campaign = campaign(account(), financeEvent.getId());
        JsonNode d =
                confirm(pending(reader, campaign, 100000), 100000, "bank-" + UUID.randomUUID())
                        .path("donation");
        JsonNode e = expenseAction(expense(60000, "BANK_TRANSFER", 0), "SUBMIT");
        d = refundRequest(d, 50000).path("donation");
        long refundId =
                api(reader, "GET", dp(d) + "/refund-requests", null, 200)
                        .path("content")
                        .get(0)
                        .path("id")
                        .asLong();
        JsonNode donation = d;
        race(
                () ->
                        finance(
                                        owner,
                                        "POST",
                                        fp + "/expenses/" + e.path("id").asLong() + "/actions",
                                        action(e, "APPROVE"),
                                        UUID.randomUUID().toString())
                                .status(),
                () ->
                        finance(
                                        owner,
                                        "POST",
                                        dp(donation) + "/refund-requests/" + refundId + "/review",
                                        command(donation)
                                                .put("expectedRequestVersion", 0)
                                                .put("decision", "APPROVE")
                                                .put("amount", 50000),
                                        UUID.randomUUID().toString())
                                .status());
        JsonNode bank = report().path("bank");
        assertThat(bank.path("refundReserved").asInt() + bank.path("expenseReserved").asInt())
                .isIn(50000, 60000);
        assertThat(bank.path("available").asInt()).isIn(40000, 50000);
    }

    private void race(Operation a, Operation b) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(2);
        doAnswer(
                        call -> {
                            backendPids.add(
                                    jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                            barrier.await(20, TimeUnit.SECONDS);
                            return call.callRealMethod();
                        })
                .when(authority)
                .caller(anyLong());
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> a.run());
            var second = executor.submit(() -> b.run());
            List<Integer> statuses =
                    List.of(first.get(40, TimeUnit.SECONDS), second.get(40, TimeUnit.SECONDS));
            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
            assertThat(backendPids).hasSize(2);
        } finally {
            executor.shutdownNow();
            doCallRealMethod().when(authority).caller(anyLong());
        }
    }

    private void rejected(String state, String sql, Object... args) {
        Throwable error = catchThrowable(() -> jdbc.update(sql, args));
        assertThat(error).isNotNull();
        Throwable cause = error;
        while (cause != null && !(cause instanceof SQLException)) {
            cause = cause.getCause();
        }
        assertThat(cause).isInstanceOf(SQLException.class);
        assertThat(((SQLException) cause).getSQLState()).isEqualTo(state);
    }

    @FunctionalInterface
    private interface Operation {
        int run() throws Exception;
    }
}
