package com.company.project.module.donation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.eventfinance.support.EventCollectionScheduler;
import com.company.project.module.eventfinance.support.EventCollectionWindow;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.storage.support.PrivateFinancialObjects;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@TestPropertySource(properties = {
    "app.event-finance.auto-close-enabled=true",
    "app.event-finance.auto-close-delay-ms=3600000"
})
class EventFinanceIntegrationTest extends DonationFinancialFixture {
    @Autowired private EventCollectionScheduler collectionScheduler;
    @MockBean protected PrivateFinancialObjects financialObjects;
    protected Event financeEvent;
    protected String fp;

    @BeforeEach
    void proofProvider() {
        when(financialObjects.available()).thenReturn(true);
        when(financialObjects.upload(anyString(), anyString(), anyLong()))
                .thenAnswer(
                        call -> {
                            assertThat(
                                            TransactionSynchronizationManager
                                                    .isActualTransactionActive())
                                    .isFalse();
                            assertThat(
                                            jdbc.queryForObject(
                                                    "select count(*) from"
                                                        + " event_finance_proof_uploads where"
                                                        + " pending_key=? and state='PENDING'",
                                                    Long.class,
                                                    (Object) call.getArgument(0)))
                                    .isEqualTo(1);
                            return new PrivateMediaFileResponse(
                                    "https://synthetic.invalid/upload",
                                    "PUT",
                                    Instant.now().plusSeconds(250),
                                    Map.of());
                        });
        when(financialObjects.seal(anyString(), anyString(), anyString(), anyLong()))
                .thenAnswer(
                        call -> {
                            assertThat(
                                            TransactionSynchronizationManager
                                                    .isActualTransactionActive())
                                    .isFalse();
                            assertThat(
                                            jdbc.queryForObject(
                                                    "select count(*) from"
                                                        + " event_finance_proof_uploads where"
                                                        + " sealed_key=? and state='VERIFYING'",
                                                    Long.class,
                                                    (Object) call.getArgument(1)))
                                    .isEqualTo(1);
                            return call.getArgument(1);
                        });
        when(financialObjects.download(anyString()))
                .thenAnswer(
                        call -> {
                            assertThat(
                                            TransactionSynchronizationManager
                                                    .isActualTransactionActive())
                                    .isFalse();
                            return new PrivateMediaFileResponse(
                                    "https://synthetic.invalid/download",
                                    "GET",
                                    Instant.now().plusSeconds(50),
                                    Map.of());
                        });
        financeEvent =
                event(
                        EventStatus.PUBLISHED,
                        LocalDateTime.of(2026, 1, 1, 9, 0),
                        EventCollectionWindow.now().plusDays(1).withNano(0),
                        null,
                        null);
        fp = base + "/" + financeEvent.getId() + "/finance";
    }

    @Test
    void approvedBudgetIsCalculatedFrozenAndRequiredForNewEventFundraising() throws Exception {
        var newEvent =
                events.saveAndFlush(
                        Event.builder()
                                .clan(clan)
                                .organizer(owner)
                                .name("Synthetic planned event")
                                .status(EventStatus.PUBLISHED)
                                .startTime(LocalDateTime.of(2026, 1, 1, 9, 0))
                                .build());
        financeEvent = newEvent;
        fp = base + "/" + financeEvent.getId() + "/finance";
        JsonNode fund = account();
        ObjectNode body =
                json.createObjectNode()
                        .put("name", "Planned bank campaign")
                        .put("purpose", "Synthetic")
                        .put("cancellationRules", "Synthetic")
                        .put("supportContact", "Synthetic")
                        .put("eventId", newEvent.getId())
                        .put("fundAccountId", fund.path("id").asLong())
                        .put("expectedFundAccountVersion", fund.path("version").asLong())
                        .put("opensAt", "2026-01-01T00:00:00")
                        .put("closesAt", "2099-01-01T00:00:00");
        JsonNode campaign = api(owner, "POST", campaignsPath(), body, 201);
        api(
                owner,
                "POST",
                campaignsPath() + "/" + campaign.path("id").asLong() + "/open",
                Map.of("expectedVersion", campaign.path("version").asLong()),
                409);
        createPlan("LIVE");
        api(reader, "GET", fp + "/plan", null, 404);
        JsonNode p = plan();
        assertThat(p.path("budgetTotal").asInt()).isEqualTo(100000);
        assertThat(p.path("items").get(0).path("plannedAmount").asInt()).isEqualTo(60000);
        planAction("APPROVE", 200);
        api(reader, "GET", fp + "/plan", null, 200);
        api(
                owner,
                "PUT",
                fp + "/plan",
                planBody("LIVE").put("expectedVersion", plan().path("version").asLong()),
                409);
        JsonNode opened =
                api(
                        owner,
                        "POST",
                        campaignsPath() + "/" + campaign.path("id").asLong() + "/open",
                        Map.of("expectedVersion", campaign.path("version").asLong()),
                        200);
        assertThat(opened.path("financePlanId").asLong()).isEqualTo(plan().path("id").asLong());
        assertThat(opened.path("targetAmount").asInt()).isEqualTo(100000);
        assertThat(plan().path("state").asText()).isEqualTo("FUNDRAISING");
    }

    @Test
    void cashIsPendingUntilVerifiedAndDonorAndRecorderRemainDistinct() throws Exception {
        startPlan("SANDBOX");
        JsonNode c = cash(100000, "cash-" + UUID.randomUUID());
        assertThat(report().path("totalReceived").asInt()).isZero();
        api(reader, "POST", fp + "/cash-contributions", cashBody(1, "forbidden"), 403);
        api(
                owner,
                "POST",
                fp + "/cash-contributions/" + c.path("id").asLong() + "/actions",
                action(c, "CONFIRM"),
                400);
        c = confirmCash(c);
        assertThat(c.path("donorId").asLong()).isEqualTo(reader.getId());
        assertThat(c.path("recordedById").asLong()).isEqualTo(owner.getId());
        assertThat(c.path("method").asText()).isEqualTo("CASH");
        assertThat(c.path("source").asText()).isEqualTo("OWNER_ATTESTED");
        assertThat(report().path("cash").path("received").asInt()).isEqualTo(100000);
        api(reader, "GET", fp + "/cash-contributions/" + c.path("id").asLong(), null, 200);
        api(newUser(), "GET", fp + "/cash-contributions/" + c.path("id").asLong(), null, 404);
        api(reader, "GET", fp + "/contributions", null, 403);
        JsonNode rows = api(owner, "GET", fp + "/contributions", null, 200).path("content");
        assertThat(rows.get(0).path("donorId").asLong()).isEqualTo(reader.getId());
        assertThat(rows.get(0).path("recordedById").asLong()).isEqualTo(owner.getId());
    }

    @Test
    void reservationsPaymentsPartialRefundAndReturnProduceCorrectBalancesAndHistory()
            throws Exception {
        startPlan("SANDBOX");
        JsonNode c = confirmCash(cash(100000, "income-" + UUID.randomUUID()));
        JsonNode e = expense(30000, "CASH", 0);
        e = expenseAction(e, "SUBMIT");
        e = expenseAction(e, "APPROVE");
        assertThat(report().path("cash").path("expenseReserved").asInt()).isEqualTo(30000);
        assertThat(report().path("cash").path("available").asInt()).isEqualTo(70000);
        JsonNode proof = proof(e, "EXPENSE_PAYMENT", false);
        api(
                owner,
                "POST",
                fp + "/expenses/" + e.path("id").asLong() + "/actions",
                action(e, "RECORD_PAYMENT")
                        .put("proofId", proof.path("id").asLong())
                        .put("reference", "payment-" + UUID.randomUUID())
                        .put("occurredAt", "2026-01-02T12:00:00"),
                200);
        e = expenseCurrent(e);
        assertThat(report().path("totalSpent").asInt()).isEqualTo(30000);
        assertThat(report().path("cash").path("expenseReserved").asInt()).isZero();
        proof = proof(c, "CASH_REFUND", true);
        api(
                owner,
                "POST",
                fp + "/cash-contributions/" + c.path("id").asLong() + "/actions",
                action(c, "REFUND")
                        .put("amount", 10000)
                        .put("proofId", proof.path("id").asLong())
                        .put("reference", "refund-" + UUID.randomUUID())
                        .put("occurredAt", "2026-01-03T12:00:00"),
                200);
        proof = proof(e, "EXPENSE_RETURN", false);
        api(
                owner,
                "POST",
                fp + "/expenses/" + e.path("id").asLong() + "/actions",
                action(e, "RECORD_RETURN")
                        .put("amount", 5000)
                        .put("proofId", proof.path("id").asLong())
                        .put("reference", "return-" + UUID.randomUUID())
                        .put("occurredAt", "2026-01-04T12:00:00"),
                200);
        JsonNode report = report();
        assertThat(report.path("totalReceived").asInt()).isEqualTo(100000);
        assertThat(report.path("totalRefunded").asInt()).isEqualTo(10000);
        assertThat(report.path("totalSpent").asInt()).isEqualTo(30000);
        assertThat(report.path("totalReturned").asInt()).isEqualTo(5000);
        assertThat(report.path("balance").asInt()).isEqualTo(65000);
        assertThat(report.path("available").asInt()).isEqualTo(65000);
        assertThat(api(owner, "GET", fp + "/entries", null, 200).path("totalElements").asInt())
                .isEqualTo(4);
        api(reader, "GET", fp + "/proofs/" + proof.path("id").asLong() + "/download", null, 403);
        api(owner, "GET", fp + "/proofs/" + proof.path("id").asLong() + "/download", null, 200);
        api(
                owner,
                "PUT",
                fp + "/expenses/" + e.path("id").asLong(),
                expenseBody(1, "CASH", 0)
                        .put("expectedVersion", expenseCurrent(e).path("version").asLong()),
                409);
    }

    @Test
    void approvalCannotUseAnotherSourceOrExceedItsBudgetOrSpendHeldMoney() throws Exception {
        startPlan("SANDBOX");
        confirmCash(cash(100000, "income-" + UUID.randomUUID()));
        JsonNode bankExpense = expenseAction(expense(10000, "BANK_TRANSFER", 0), "SUBMIT");
        api(
                owner,
                "POST",
                fp + "/expenses/" + bankExpense.path("id").asLong() + "/actions",
                action(bankExpense, "APPROVE"),
                409);
        JsonNode overBudget = expenseAction(expense(60001, "CASH", 0), "SUBMIT");
        api(
                owner,
                "POST",
                fp + "/expenses/" + overBudget.path("id").asLong() + "/actions",
                action(overBudget, "APPROVE"),
                409);
        JsonNode first =
                expenseAction(expenseAction(expense(60000, "CASH", 0), "SUBMIT"), "APPROVE");
        JsonNode second = expenseAction(expense(40000, "CASH", 1), "SUBMIT");
        expenseAction(second, "APPROVE");
        assertThat(report().path("available").asInt()).isZero();
        JsonNode third = expenseAction(expense(1, "CASH", 1), "SUBMIT");
        api(
                owner,
                "POST",
                fp + "/expenses/" + third.path("id").asLong() + "/actions",
                action(third, "APPROVE"),
                409);
        expenseAction(first, "CANCEL");
        assertThat(report().path("available").asInt()).isEqualTo(60000);
    }

    @Test
    void ownerCanReviseCommittedBudgetWithoutReplacingItems() throws Exception {
        startPlan("SANDBOX");
        confirmCash(cash(120000, "amend-income-" + UUID.randomUUID()));
        JsonNode original = plan();
        JsonNode item = original.path("items").get(0);
        JsonNode expense = expenseAction(expense(70000, "CASH", 0), "SUBMIT");
        api(owner, "POST", fp + "/expenses/" + expense.path("id").asLong() + "/actions",
                action(expense, "APPROVE"), 409);
        var amendment = Map.of("expectedVersion", plan().path("version").asLong(),
                "reason", "Synthetic higher prices",
                "items", List.of(Map.of("id", item.path("id").asLong(), "quantity", 1, "unitCost", 70000),
                        Map.of("id", original.path("items").get(1).path("id").asLong(), "quantity", 1, "unitCost", 40000)));
        api(reader, "PATCH", fp + "/plan/budget", amendment, 403);
        String key = UUID.randomUUID().toString();
        JsonNode revised = api(owner, "PATCH", fp + "/plan/budget", amendment, key, 200);
        assertThat(api(owner, "PATCH", fp + "/plan/budget", amendment, key, 200)).isEqualTo(revised);
        assertThat(plan().path("budgetTotal").asInt()).isEqualTo(110000);
        assertThat(plan().path("items").get(0).path("id")).isEqualTo(item.path("id"));
        expenseAction(expense, "APPROVE");
        api(owner, "PATCH", fp + "/plan/budget", Map.of("expectedVersion", plan().path("version").asLong(),
                "reason", "Synthetic below commitment",
                "items", List.of(Map.of("id", item.path("id").asLong(), "quantity", 1, "unitCost", 69999),
                        Map.of("id", original.path("items").get(1).path("id").asLong(), "quantity", 1, "unitCost", 40000))), 409);
        JsonNode history = api(owner, "GET", fp + "/history", null, 200);
        assertThat(history.path("content").findValues("newTotal")).contains(json.valueToTree(110000));
        assertThat(plan().path("budgetRevision").asInt()).isEqualTo(original.path("budgetRevision").asInt() + 1);
    }

    @Test
    void ownerCanAppendBudgetItemsInAnExistingPlan() throws Exception {
        startPlan("SANDBOX");
        JsonNode before = plan();
        List<Map<String, Object>> existing = new ArrayList<>();
        for (JsonNode item : before.path("items")) {
            existing.add(Map.of("id", item.path("id").asLong(), "quantity", item.path("quantity").asInt(),
                    "unitCost", item.path("unitCost").asInt()));
        }
        var revision = Map.of("expectedVersion", before.path("version").asLong(),
                "reason", "Synthetic addition", "items", existing,
                "newItems", List.of(Map.of("name", "Tea", "quantity", 2, "unitCost", 5000)));
        api(reader, "PATCH", fp + "/plan/budget", revision, 403);
        String key = UUID.randomUUID().toString();
        JsonNode result = api(owner, "PATCH", fp + "/plan/budget", revision, key, 200);
        assertThat(api(owner, "PATCH", fp + "/plan/budget", revision, key, 200)).isEqualTo(result);
        JsonNode after = plan();
        assertThat(after.path("items").size()).isEqualTo(3);
        assertThat(after.path("items").get(0)).isEqualTo(before.path("items").get(0));
        assertThat(after.path("items").get(1)).isEqualTo(before.path("items").get(1));
        var item = after.path("items").get(2);
        assertThat(item.path("name").asText()).isEqualTo("Tea");
        assertThat(item.path("workState").asText()).isEqualTo("TODO");
        assertThat(after.path("budgetTotal").asInt()).isEqualTo(before.path("budgetTotal").asInt() + 10000);
        assertThat(report().path("budgetItems").findValues("id")).contains(item.path("id"));
        var history = api(owner, "GET", fp + "/history", null, 200);
        assertThat(history.path("content").findValues("oldQuantity")).contains(json.valueToTree(0));
        assertThat(expense(5000, "CASH", 2).path("budgetItemId")).isEqualTo(item.path("id"));
    }

    @Test
    void cutoffStopsNewCashBeforeWorkerAndAutoClosesOnceWithoutSettling() throws Exception {
        startPlan("LIVE");
        JsonNode campaign = campaign(account(), financeEvent.getId());
        long campaignId = campaign.path("id").asLong();
        JsonNode receipt = cash(10000, "pre-cutoff-" + UUID.randomUUID());
        LocalDateTime cutoff = EventCollectionWindow.now().minusMinutes(1).withNano(0);
        api(owner, "PATCH", fp + "/plan/collection-deadline", Map.of(
                "expectedVersion", plan().path("version").asLong(), "closesAt", cutoff.format(
                        DateTimeFormatter.ISO_LOCAL_DATE_TIME), "reason", "Synthetic early close"), 200);
        api(owner, "POST", fp + "/cash-contributions", cashBody(10000, "post-cutoff-" + UUID.randomUUID()), 409);
        api(reader, "POST", campaignsPath() + "/" + campaignId + "/donations", claim(campaign, 10000), 409);
        collectionScheduler.processDue(cutoff.minusSeconds(1));
        assertThat(plan().path("state").asText()).isEqualTo("FUNDRAISING");
        collectionScheduler.processDue(cutoff);
        collectionScheduler.processDue(cutoff);
        assertThat(jdbc.queryForObject("select status from donation_campaigns where id=?",
                String.class, campaignId)).isEqualTo("CLOSED");
        assertThat(jdbc.queryForObject("select auto_closed_cutoff from donation_campaigns where id=?",
                LocalDateTime.class, campaignId)).isEqualTo(cutoff);
        assertThat(plan().path("state").asText()).isEqualTo("CLOSED");
        assertThat(plan().path("collectionCloseMode").asText()).isEqualTo("AUTO");
        assertThat(jdbc.queryForObject("select count(*) from event_finance_commands where plan_id=?"
                + " and operation like 'PLAN_AUTO_CLOSE:%' and actor_id is null",
                Long.class, plan().path("id").asLong())).isEqualTo(1);
        confirmCash(receipt);
        assertThat(report().path("totalReceived").asInt()).isEqualTo(10000);
        planAction("SETTLE", 409);
    }

    @Test
    void idempotentReplayDoesNotCreateSecondCashReceiptAndChangedPayloadConflicts()
            throws Exception {
        startPlan("SANDBOX");
        ObjectNode body = cashBody(10000, "one-receipt-" + UUID.randomUUID());
        String key = UUID.randomUUID().toString();
        JsonNode first = api(owner, "POST", fp + "/cash-contributions", body, key, 201);
        JsonNode replay = api(owner, "POST", fp + "/cash-contributions", body, key, 201);
        assertThat(replay).isEqualTo(first);
        api(
                owner,
                "POST",
                fp + "/cash-contributions",
                body.deepCopy().put("amount", 20000),
                key,
                409);
        api(
                owner,
                "POST",
                fp + "/cash-contributions",
                cashBody(10000, body.path("receiptNumber").asText()),
                409);
        assertThat(
                        api(owner, "GET", fp + "/cash-contributions", null, 200)
                                .path("totalElements")
                                .asInt())
                .isEqualTo(1);
    }

    @Test
    void staleUploadCannotBecomeVerifiedAfterItsTargetChanges() throws Exception {
        startPlan("SANDBOX");
        JsonNode c = cash(10000, "pending-" + UUID.randomUUID());
        ObjectNode upload =
                json.createObjectNode()
                        .put("expectedVersion", c.path("version").asLong())
                        .put("cashContributionId", c.path("id").asLong())
                        .put("purpose", "CASH_RECEIPT")
                        .put("mime", "image/png")
                        .put("sizeBytes", 8);
        JsonNode ticket = api(owner, "POST", fp + "/proof-uploads", upload, 201).path("proof");
        doAnswer(
                        call -> {
                            assertThat(
                                            TransactionSynchronizationManager
                                                    .isActualTransactionActive())
                                    .isFalse();
                            jdbc.update(
                                    "update event_cash_contributions set"
                                        + " state='REJECTED',version=version+1 where id=?",
                                    c.path("id").asLong());
                            return call.getArgument(1);
                        })
                .when(financialObjects)
                .seal(anyString(), anyString(), anyString(), anyLong());
        api(
                owner,
                "POST",
                fp + "/proof-uploads/" + ticket.path("id").asLong() + "/finalize",
                Map.of("expectedVersion", c.path("version").asLong()),
                409);
        assertThat(
                        jdbc.queryForObject(
                                "select state from event_finance_proof_uploads where id=?",
                                String.class,
                                ticket.path("id").asLong()))
                .isEqualTo("FAILED");
        assertThat(report().path("totalReceived").asInt()).isZero();
    }

    @Test
    void settlementRejectsPendingWorkThenFreezesItsReportAndFurtherCommands() throws Exception {
        startPlan("SANDBOX");
        JsonNode c = cash(10000, "pending-" + UUID.randomUUID());
        planAction("CLOSE", 200);
        planAction("SETTLE", 409);
        api(
                owner,
                "POST",
                fp + "/cash-contributions/" + c.path("id").asLong() + "/actions",
                action(c, "REJECT"),
                200);
        jdbc.update("update events set end_time=null where id=?", financeEvent.getId());
        planAction("SETTLE", 409);
        jdbc.update("update events set end_time=? where id=?",
                EventCollectionWindow.now().minusMinutes(1), financeEvent.getId());
        ObjectNode body = action(plan(), "SETTLE");
        String key = UUID.randomUUID().toString();
        JsonNode result = api(owner, "POST", fp + "/plan/actions", body, key, 200);
        assertThat(api(owner, "POST", fp + "/plan/actions", body, key, 200)).isEqualTo(result);
        JsonNode report = report();
        assertThat(report.path("state").asText()).isEqualTo("SETTLED");
        jdbc.update(
                "update events set name='Changed after settlement' where id=?",
                financeEvent.getId());
        assertThat(report()).isEqualTo(report);
        api(owner, "POST", fp + "/cash-contributions", cashBody(1, "after-settle"), 409);
    }

    @Test
    void bankRefundApprovalRespectsTheMoneyAlreadyReservedForExpenses() throws Exception {
        createPlan("LIVE");
        planAction("APPROVE", 200);
        JsonNode campaign = campaign(account(), financeEvent.getId());
        JsonNode d = pending(reader, campaign, 100000);
        d = confirm(d, 100000, "bank-" + UUID.randomUUID()).path("donation");
        JsonNode e =
                expenseAction(
                        expenseAction(expense(60000, "BANK_TRANSFER", 0), "SUBMIT"), "APPROVE");
        JsonNode request = refundRequest(d, 50000);
        d = request.path("donation");
        JsonNode refunds =
                api(reader, "GET", dp(d) + "/refund-requests", null, 200).path("content");
        long refundId = refunds.get(0).path("id").asLong();
        api(
                owner,
                "POST",
                dp(d) + "/refund-requests/" + refundId + "/review",
                command(d)
                        .put("expectedRequestVersion", 0)
                        .put("decision", "APPROVE")
                        .put("amount", 50000),
                409);
        assertThat(report().path("bank").path("available").asInt()).isEqualTo(40000);
        expenseAction(e, "CANCEL");
        approve(d, refundId, 50000);
        assertThat(report().path("bank").path("refundReserved").asInt()).isEqualTo(50000);
        assertThat(report().path("bank").path("available").asInt()).isEqualTo(50000);
        JsonNode list = api(owner, "GET", fp + "/contributions", null, 200).path("content");
        assertThat(list.get(0).path("method").asText()).isEqualTo("BANK_TRANSFER");
        assertThat(list.get(0).path("recordedById").asLong()).isEqualTo(owner.getId());
    }

    @Test
    void missingStorageUnknownFieldsInvalidAmountsAndPrivateReadsFailClosed() throws Exception {
        startPlan("SANDBOX");
        JsonNode c = cash(10000, "pending-" + UUID.randomUUID());
        when(financialObjects.available()).thenReturn(false);
        api(
                owner,
                "POST",
                fp + "/proof-uploads",
                Map.of(
                        "expectedVersion",
                        0,
                        "purpose",
                        "CASH_RECEIPT",
                        "cashContributionId",
                        c.path("id").asLong(),
                        "mime",
                        "image/png",
                        "sizeBytes",
                        8),
                503);
        api(owner, "POST", fp + "/cash-contributions", cashBody(0, "zero"), 400);
        api(
                owner,
                "POST",
                fp + "/cash-contributions",
                cashBody(1, "unknown").put("confirmedById", owner.getId()),
                400);
        api(owner, "GET", fp + "/cash-contributions?size=101", null, 400);
        api(reader, "GET", fp + "/entries", null, 403);
        api(null, "GET", fp + "/report", null, 401);
    }

    protected ObjectNode planBody(String environment) {
        ObjectNode body =
                json.createObjectNode()
                        .put("name", "Synthetic finance plan")
                        .put("purpose", "Synthetic event budget")
                        .put("environment", environment);
        var rows = body.putArray("items");
        rows.addObject()
                .put("name", "Synthetic meals")
                .put("quantity", 2)
                .put("unitCost", 30000)
                .put("assigneeId", reader.getId());
        rows.addObject().put("name", "Synthetic venue").put("quantity", 1).put("unitCost", 40000);
        return body;
    }

    @Test
    void donorCanDiscoverOnlyOwnCashAndDownloadItsProofAfterLeavingClan() throws Exception {
        startPlan("SANDBOX");
        JsonNode c = confirmCash(cash(10000, "donor-" + UUID.randomUUID()));
        ObjectNode own =
                cashBody(20000, "owner-" + UUID.randomUUID()).put("donorId", owner.getId());
        api(owner, "POST", fp + "/cash-contributions", own, 201);
        JsonNode mine = api(reader, "GET", fp + "/cash-contributions/me", null, 200);
        assertThat(mine.path("totalElements").asInt()).isEqualTo(1);
        assertThat(mine.path("content").get(0).path("id").asLong())
                .isEqualTo(c.path("id").asLong());
        long proofId = c.path("proofIds").get(0).asLong();
        api(reader, "GET", fp + "/proofs/" + proofId + "/download", null, 200);
        jdbc.update(
                "delete from clan_memberships where clan_id=? and user_id=?",
                clan.getId(),
                reader.getId());
        api(reader, "GET", fp + "/cash-contributions/me", null, 200);
        api(reader, "GET", fp + "/cash-contributions/" + c.path("id").asLong(), null, 200);
        api(reader, "GET", fp + "/proofs/" + proofId + "/download", null, 200);
        api(reader, "GET", fp + "/report", null, 404);
    }

    @Test
    void membersSeeApprovedExpenseAmountsWithPrivatePaymentDetailsRedacted() throws Exception {
        startPlan("SANDBOX");
        confirmCash(cash(100000, "income-" + UUID.randomUUID()));
        JsonNode e = expense(30000, "CASH", 0);
        assertThat(api(reader, "GET", fp + "/expenses", null, 200).path("totalElements").asInt())
                .isZero();
        api(reader, "GET", fp + "/expenses/" + e.path("id").asLong(), null, 404);
        e = expenseAction(expenseAction(e, "SUBMIT"), "APPROVE");
        JsonNode visible = api(reader, "GET", fp + "/expenses/" + e.path("id").asLong(), null, 200);
        assertThat(visible.path("amount").asInt()).isEqualTo(30000);
        assertThat(visible.path("payee").isNull()).isTrue();
        assertThat(visible.path("decisionReason").isNull()).isTrue();
        assertThat(visible.path("proofIds").isEmpty()).isTrue();
        assertThat(api(owner, "GET", fp + "/history", null, 200).path("totalElements").asInt())
                .isGreaterThan(3);
        api(reader, "GET", fp + "/history", null, 403);
    }

    protected void createPlan(String environment) throws Exception {
        api(owner, "POST", fp + "/plan", planBody(environment), 201);
    }

    protected void startPlan(String environment) throws Exception {
        createPlan(environment);
        planAction("APPROVE", 200);
        planAction("OPEN", 200);
    }

    protected JsonNode plan() throws Exception {
        return api(owner, "GET", fp + "/plan", null, 200);
    }

    protected JsonNode report() throws Exception {
        return api(owner, "GET", fp + "/report", null, 200);
    }

    protected void planAction(String action, int expected) throws Exception {
        api(owner, "POST", fp + "/plan/actions", action(plan(), action), expected);
    }

    protected ObjectNode action(JsonNode resource, String action) {
        return json.createObjectNode()
                .put("expectedVersion", resource.path("version").asLong())
                .put("action", action)
                .put("reason", "Synthetic financial operation");
    }

    protected ObjectNode cashBody(int amount, String receipt) throws Exception {
        return json.createObjectNode()
                .put("expectedVersion", plan().path("version").asLong())
                .put("donorId", reader.getId())
                .put("collectedById", owner.getId())
                .put("receiptNumber", receipt)
                .put("amount", amount)
                .put("receivedAt", "2026-01-01T12:00:00")
                .put("note", "Synthetic cash receipt");
    }

    protected JsonNode cash(int amount, String receipt) throws Exception {
        JsonNode command =
                api(owner, "POST", fp + "/cash-contributions", cashBody(amount, receipt), 201);
        return api(
                owner,
                "GET",
                fp + "/cash-contributions/" + command.path("resourceId").asLong(),
                null,
                200);
    }

    protected JsonNode confirmCash(JsonNode c) throws Exception {
        JsonNode proof = proof(c, "CASH_RECEIPT", true);
        api(
                owner,
                "POST",
                fp + "/cash-contributions/" + c.path("id").asLong() + "/actions",
                action(c, "CONFIRM").put("proofId", proof.path("id").asLong()),
                200);
        return api(owner, "GET", fp + "/cash-contributions/" + c.path("id").asLong(), null, 200);
    }

    protected JsonNode proof(JsonNode target, String purpose, boolean cash) throws Exception {
        ObjectNode body =
                json.createObjectNode()
                        .put("expectedVersion", target.path("version").asLong())
                        .put(cash ? "cashContributionId" : "expenseId", target.path("id").asLong())
                        .put("purpose", purpose)
                        .put("mime", "image/png")
                        .put("sizeBytes", 8);
        JsonNode ticket = api(owner, "POST", fp + "/proof-uploads", body, 201).path("proof");
        return api(
                owner,
                "POST",
                fp + "/proof-uploads/" + ticket.path("id").asLong() + "/finalize",
                Map.of("expectedVersion", target.path("version").asLong()),
                200);
    }

    protected ObjectNode expenseBody(int amount, String method, int item) throws Exception {
        JsonNode p = plan();
        return json.createObjectNode()
                .put("expectedVersion", p.path("version").asLong())
                .put("budgetItemId", p.path("items").get(item).path("id").asLong())
                .put("description", "Synthetic expense")
                .put("payee", "Synthetic supplier")
                .put("method", method)
                .put("amount", amount);
    }

    protected JsonNode expense(int amount, String method, int item) throws Exception {
        JsonNode result =
                api(owner, "POST", fp + "/expenses", expenseBody(amount, method, item), 201);
        return expenseCurrent(
                json.createObjectNode().put("id", result.path("resourceId").asLong()));
    }

    protected JsonNode expenseCurrent(JsonNode expense) throws Exception {
        JsonNode rows = api(owner, "GET", fp + "/expenses", null, 200).path("content");
        for (JsonNode row : rows) {
            if (row.path("id").asLong() == expense.path("id").asLong()) {
                return row;
            }
        }
        throw new AssertionError("Synthetic expense not found");
    }

    protected JsonNode expenseAction(JsonNode e, String action) throws Exception {
        api(
                owner,
                "POST",
                fp + "/expenses/" + e.path("id").asLong() + "/actions",
                action(e, action),
                200);
        return expenseCurrent(e);
    }
}
