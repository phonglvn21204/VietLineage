package com.company.project.module.donation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.eventfinance.support.EventCollectionScheduler;
import com.company.project.module.eventfinance.support.EventCollectionWindow;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.storage.support.PrivateFinancialObjects;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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

    @ParameterizedTest
    @ValueSource(strings = {"missing", "inactive", "pending", "outsider"})
    void draftReplacementChecksEveryAssigneeBeforeRemovingExistingBudget(String invalid) throws Exception {
        createPlan("SANDBOX");
        User candidate = newUser();
        long assignee = candidate.getId();
        switch (invalid) {
            case "missing" -> assignee = Long.MAX_VALUE;
            case "inactive" -> {
                membership(candidate, clan, MembershipStatus.ACTIVE);
                candidate.setStatus(UserStatus.INACTIVE);
                users.saveAndFlush(candidate);
            }
            case "pending" -> membership(candidate, clan, MembershipStatus.PENDING);
            case "outsider" -> { }
            default -> throw new IllegalArgumentException(invalid);
        }
        JsonNode original = plan();
        ObjectNode body = planBody("LIVE").put("expectedVersion", original.path("version").asLong())
                .put("name", "Replacement must not persist");
        ((ObjectNode) body.path("items").get(0)).put("assigneeId", owner.getId());
        ((ObjectNode) body.path("items").get(1)).put("assigneeId", assignee);
        assertFinanceFailure(reader, "PUT", fp + "/plan", body, UUID.randomUUID().toString(), 403, null);
        assertFinanceFailure(owner, "PUT", fp + "/plan", body, UUID.randomUUID().toString(),
                400, "INVALID_EVENT_FINANCE_REQUEST");
        assertThat(plan()).isEqualTo(original);
    }

    @Test
    void draftReplacementAllowsOwnerAndUnassignedItemsAndReplaysWithoutReplacingThemAgain() throws Exception {
        createPlan("SANDBOX");
        JsonNode before = plan();
        ObjectNode body = planBody("LIVE").put("expectedVersion", before.path("version").asLong())
                .put("name", "Revised draft").put("purpose", "Revised purpose");
        ((ObjectNode) body.path("items").get(0)).put("assigneeId", owner.getId()).put("quantity", 3);
        assertFinanceFailure(reader, "PUT", fp + "/plan", body, UUID.randomUUID().toString(), 403, null);
        String key = UUID.randomUUID().toString();
        JsonNode result = api(owner, "PUT", fp + "/plan", body, key, 200);
        JsonNode after = plan();
        assertThat(after.path("name").asText()).isEqualTo("Revised draft");
        assertThat(after.path("purpose").asText()).isEqualTo("Revised purpose");
        assertThat(after.path("environment").asText()).isEqualTo("LIVE");
        assertThat(after.path("state").asText()).isEqualTo("DRAFT");
        assertThat(after.path("budgetTotal").asInt()).isEqualTo(130000);
        assertThat(after.path("budgetRevision").asInt()).isEqualTo(before.path("budgetRevision").asInt() + 1);
        // Existing implementation flushes the changed budget, then touches and flushes the plan.
        assertThat(after.path("version").asLong()).isEqualTo(before.path("version").asLong() + 2);
        assertThat(result.path("resultVersion").asLong()).isEqualTo(after.path("version").asLong());
        assertThat(after.path("items").findValues("id")).doesNotContainAnyElementsOf(before.path("items").findValues("id"));
        assertThat(after.at("/items/0/assigneeId").asLong()).isEqualTo(owner.getId());
        assertThat(after.at("/items/1/assigneeId").isNull()).isTrue();
        var saved = financeSnapshot();
        assertThat(api(owner, "PUT", fp + "/plan", body, key, 200)).isEqualTo(result);
        assertThat(financeSnapshot()).isEqualTo(saved);
    }

    @Test
    void creationReplayRechecksCurrentOwnerBeforeReturningItsStoredReceipt() throws Exception {
        ObjectNode body = planBody("SANDBOX");
        String key = UUID.randomUUID().toString();
        JsonNode created = api(owner, "POST", fp + "/plan", body, key, 201);
        var saved = financeSnapshot();
        assertThat(api(owner, "POST", fp + "/plan", body, key, 201)).isEqualTo(created);
        assertThat(financeSnapshot()).isEqualTo(saved);
        assertFinanceFailure(reader, "POST", fp + "/plan", body, key, 403, null);
        // Sequential authority revocation fixture; this does not claim a concurrent lock race.
        jdbc.update("update clans set owner_id=? where id=?", reader.getId(), clan.getId());
        assertFinanceFailure(owner, "POST", fp + "/plan", body, key, 403, null);
        JsonNode retained = api(reader, "GET", fp + "/plan", null, 200);
        assertThat(retained.path("id").asLong()).isEqualTo(created.path("resourceId").asLong());
        assertThat(retained.path("items").size()).isEqualTo(2);
    }

    @Test
    void onlyOwnerMayUpdateAssignedWorkAndReplayCannotOverwriteLaterProgress() throws Exception {
        startPlan("SANDBOX");
        JsonNode before = plan();
        JsonNode item = before.path("items").get(0);
        String path = fp + "/plan/items/" + item.path("id").asLong() + "/progress";
        var first = Map.of("expectedVersion", item.path("version").asLong(), "workState", "IN_PROGRESS");
        assertFinanceFailure(reader, "PATCH", path, first, UUID.randomUUID().toString(), 403, null);
        String key = UUID.randomUUID().toString();
        JsonNode receipt = api(owner, "PATCH", path, first, key, 200);
        JsonNode advanced = plan();
        assertThat(advanced.at("/items/0/workState").asText()).isEqualTo("IN_PROGRESS");
        assertThat(advanced.at("/items/0/version").asLong()).isEqualTo(item.path("version").asLong() + 1);
        assertThat(advanced.path("budgetTotal")).isEqualTo(before.path("budgetTotal"));
        assertThat(advanced.path("budgetRevision")).isEqualTo(before.path("budgetRevision"));
        assertThat(advanced.path("items").get(1)).isEqualTo(before.path("items").get(1));
        api(owner, "PATCH", path, Map.of("expectedVersion", advanced.at("/items/0/version").asLong(),
                "workState", "DONE"), 200);
        var saved = financeSnapshot();
        assertThat(api(owner, "PATCH", path, first, key, 200)).isEqualTo(receipt);
        assertThat(financeSnapshot()).isEqualTo(saved);
        assertThat(plan().at("/items/0/workState").asText()).isEqualTo("DONE");
        assertFinanceFailure(owner, "PATCH", path, first, UUID.randomUUID().toString(),
                409, "EVENT_FINANCE_VERSION_CONFLICT");
    }

    @Test
    void cancelledEventCannotChangeCollectionDeadlineOrCreateAnAuditCommand() throws Exception {
        createPlan("SANDBOX");
        jdbc.update("update events set status='CANCELLED' where id=?", financeEvent.getId());
        ObjectNode body = json.createObjectNode().put("expectedVersion", plan().path("version").asLong())
                .put("reason", "Synthetic deadline").putNull("closesAt");
        assertFinanceFailure(reader, "PATCH", fp + "/plan/collection-deadline", body,
                UUID.randomUUID().toString(), 403, null);
        assertFinanceFailure(owner, "PATCH", fp + "/plan/collection-deadline", body,
                UUID.randomUUID().toString(), 409, "EVENT_FINANCE_STATE_CONFLICT");
    }

    @Test
    void eventWithoutEndMayUseExplicitDeadlineAndItsReplayKeepsVersionAndAuditStable() throws Exception {
        createPlan("SANDBOX");
        jdbc.update("update events set end_time=null where id=?", financeEvent.getId());
        JsonNode original = plan();
        String deadline = EventCollectionWindow.now().plusDays(2).withNano(0).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        var body = Map.of("expectedVersion", original.path("version").asLong(),
                "reason", "Synthetic deadline", "closesAt", deadline);
        assertFinanceFailure(reader, "PATCH", fp + "/plan/collection-deadline", body,
                UUID.randomUUID().toString(), 403, null);
        String key = UUID.randomUUID().toString();
        JsonNode receipt = api(owner, "PATCH", fp + "/plan/collection-deadline", body, key, 200);
        assertThat(LocalDateTime.parse(plan().path("collectionClosesAt").asText())).isEqualTo(LocalDateTime.parse(deadline));
        assertThat(plan().path("version").asLong()).isEqualTo(original.path("version").asLong() + 1);
        assertThat(plan().path("items")).isEqualTo(original.path("items"));
        var saved = financeSnapshot();
        assertThat(api(owner, "PATCH", fp + "/plan/collection-deadline", body, key, 200)).isEqualTo(receipt);
        assertThat(financeSnapshot()).isEqualTo(saved);
    }

    @Test
    void openBankCampaignPreventsManualClosingWithoutChangingEitherLifecycle() throws Exception {
        createPlan("LIVE");
        planAction("APPROVE", 200);
        JsonNode campaign = campaign(account(), financeEvent.getId());
        ObjectNode body = action(plan(), "CLOSE");
        assertFinanceFailure(reader, "POST", fp + "/plan/actions", body, UUID.randomUUID().toString(), 403, null);
        assertFinanceFailure(owner, "POST", fp + "/plan/actions", body, UUID.randomUUID().toString(),
                409, "EVENT_FINANCE_STATE_CONFLICT");
        assertThat(plan().path("state").asText()).isEqualTo("FUNDRAISING");
        assertThat(jdbc.queryForObject("select status from donation_campaigns where id=?", String.class,
                campaign.path("id").asLong())).isEqualTo("OPEN");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONFIRM", "REJECT"})
    void cashDecisionReplayDoesNotDuplicateItsEntryOrRewriteTheDecision(String decision) throws Exception {
        startPlan("SANDBOX");
        JsonNode receipt = cash(10000, "decision-" + UUID.randomUUID());
        String path = fp + "/cash-contributions/" + receipt.path("id").asLong() + "/actions";
        ObjectNode body = action(receipt, decision);
        if (decision.equals("CONFIRM")) {
            body.put("proofId", proof(receipt, "CASH_RECEIPT", true).path("id").asLong());
        }
        assertFinanceFailure(reader, "POST", path, body, UUID.randomUUID().toString(), 403, null);
        String key = UUID.randomUUID().toString();
        JsonNode result = api(owner, "POST", path, body, key, 200);
        assertThat(result.path("state").asText()).isEqualTo(decision.equals("CONFIRM") ? "CONFIRMED" : "REJECTED");
        var saved = financeSnapshot();
        assertThat(api(owner, "POST", path, body, key, 200)).isEqualTo(result);
        assertThat(financeSnapshot()).isEqualTo(saved);
        assertThat(api(owner, "GET", fp + "/entries", null, 200).path("totalElements").asInt())
                .isEqualTo(decision.equals("CONFIRM") ? 1 : 0);
    }

    @Test
    void expenseCreationReplayCannotCreateAnotherExpenseOrSwitchItsBudgetItem() throws Exception {
        startPlan("SANDBOX");
        ObjectNode body = expenseBody(10000, "CASH", 0);
        assertFinanceFailure(reader, "POST", fp + "/expenses", body, UUID.randomUUID().toString(), 403, null);
        String key = UUID.randomUUID().toString();
        JsonNode created = api(owner, "POST", fp + "/expenses", body, key, 201);
        var saved = financeSnapshot();
        assertThat(api(owner, "POST", fp + "/expenses", body, key, 201)).isEqualTo(created);
        assertThat(financeSnapshot()).isEqualTo(saved);
        assertFinanceFailure(owner, "POST", fp + "/expenses", body.deepCopy()
                .put("budgetItemId", plan().at("/items/1/id").asLong()), key,
                409, "EVENT_FINANCE_COMMAND_CONFLICT");
        assertThat(api(owner, "GET", fp + "/expenses", null, 200).path("totalElements").asInt()).isEqualTo(1);
        assertThat(created.path("state").asText()).isEqualTo("DRAFT");
    }

    @Test
    void rejectedExpenseMayBeEditedAndOldEditReplayCannotResetItsLaterSubmission() throws Exception {
        startPlan("SANDBOX");
        JsonNode expense = expenseAction(expense(10000, "CASH", 0), "SUBMIT");
        String path = fp + "/expenses/" + expense.path("id").asLong();
        assertFinanceFailure(reader, "POST", path + "/actions", action(expense, "REJECT"),
                UUID.randomUUID().toString(), 403, null);
        expense = expenseAction(expense, "REJECT");
        assertThat(expense.path("state").asText()).isEqualTo("REJECTED");
        assertThat(expense.path("decisionReason").asText()).isEqualTo("Synthetic financial operation");
        ObjectNode body = expenseBody(12000, "CASH", 1).put("expectedVersion", expense.path("version").asLong())
                .put("payee", "Revised synthetic supplier");
        assertFinanceFailure(reader, "PUT", path, body, UUID.randomUUID().toString(), 403, null);
        String key = UUID.randomUUID().toString();
        JsonNode edited = api(owner, "PUT", path, body, key, 200);
        JsonNode current = api(owner, "GET", path, null, 200);
        assertThat(current.path("state").asText()).isEqualTo("DRAFT");
        assertThat(current.path("amount").asInt()).isEqualTo(12000);
        assertThat(current.path("budgetItemId").asLong()).isEqualTo(body.path("budgetItemId").asLong());
        assertThat(current.path("payee").asText()).isEqualTo("Revised synthetic supplier");
        expenseAction(current, "SUBMIT");
        var saved = financeSnapshot();
        assertThat(api(owner, "PUT", path, body, key, 200)).isEqualTo(edited);
        assertThat(financeSnapshot()).isEqualTo(saved);
        assertThat(api(owner, "GET", path, null, 200).path("state").asText()).isEqualTo("SUBMITTED");
    }

    @Test
    void approvalReplayAfterPaymentDoesNotReserveFundsOrChangePaidExpenseAgain() throws Exception {
        startPlan("SANDBOX");
        confirmCash(cash(100000, "income-" + UUID.randomUUID()));
        JsonNode expense = expenseAction(expense(30000, "CASH", 0), "SUBMIT");
        String path = fp + "/expenses/" + expense.path("id").asLong() + "/actions";
        ObjectNode approval = action(expense, "APPROVE");
        assertFinanceFailure(reader, "POST", path, approval, UUID.randomUUID().toString(), 403, null);
        String key = UUID.randomUUID().toString();
        JsonNode receipt = api(owner, "POST", path, approval, key, 200);
        expense = expenseCurrent(expense);
        payExpense(expense, "paid-" + UUID.randomUUID());
        var saved = financeSnapshot();
        assertThat(api(owner, "POST", path, approval, key, 200)).isEqualTo(receipt);
        assertThat(financeSnapshot()).isEqualTo(saved);
        assertThat(expenseCurrent(expense).path("state").asText()).isEqualTo("PAID");
        assertThat(report().at("/cash/expenseReserved").asInt()).isZero();
        assertThat(report().at("/cash/available").asInt()).isEqualTo(70000);
    }

    @ParameterizedTest
    @ValueSource(strings = {"before-receipt", "above-remainder", "future"})
    void invalidCashRefundPreservesReceiptProofBalancesAndCommandHistory(String invalid) throws Exception {
        startPlan("SANDBOX");
        JsonNode receipt = confirmCash(cash(100000, "refund-" + UUID.randomUUID()));
        JsonNode proof = proof(receipt, "CASH_REFUND", true);
        String occurred = invalid.equals("future")
                ? EventCollectionWindow.now().plusDays(1).withNano(0).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                : invalid.equals("before-receipt") ? "2026-01-01T11:59:59" : "2026-01-02T12:00:00";
        ObjectNode body = action(receipt, "REFUND").put("proofId", proof.path("id").asLong())
                .put("amount", invalid.equals("above-remainder") ? 100001 : 10000)
                .put("reference", "rejected-" + UUID.randomUUID()).put("occurredAt", occurred);
        String path = fp + "/cash-contributions/" + receipt.path("id").asLong() + "/actions";
        assertFinanceFailure(reader, "POST", path, body, UUID.randomUUID().toString(), 403, null);
        assertFinanceFailure(owner, "POST", path, body, UUID.randomUUID().toString(),
                invalid.equals("future") ? 400 : 409,
                invalid.equals("future") ? "INVALID_EVENT_FINANCE_REQUEST" : "EVENT_FINANCE_INSUFFICIENT_FUNDS");
        assertThat(report().path("totalRefunded").asInt()).isZero();
        assertThat(report().at("/cash/available").asInt()).isEqualTo(100000);
    }

    @Test
    void cashRefundMayReturnTheEntireBalanceAtTheExactReceiptTime() throws Exception {
        startPlan("SANDBOX");
        JsonNode receipt = confirmCash(cash(100000, "full-refund-" + UUID.randomUUID()));
        JsonNode proof = proof(receipt, "CASH_REFUND", true);
        ObjectNode body = action(receipt, "REFUND").put("proofId", proof.path("id").asLong()).put("amount", 100000)
                .put("reference", "full-refund-" + UUID.randomUUID()).put("occurredAt", "2026-01-01T12:00:00");
        String path = fp + "/cash-contributions/" + receipt.path("id").asLong() + "/actions";
        assertFinanceFailure(reader, "POST", path, body, UUID.randomUUID().toString(), 403, null);
        api(owner, "POST", path, body, 200);
        JsonNode retained = api(owner, "GET", fp + "/cash-contributions/" + receipt.path("id").asLong(), null, 200);
        assertThat(retained.path("state").asText()).isEqualTo("CONFIRMED");
        assertThat(retained.path("amount").asInt()).isEqualTo(100000);
        assertThat(retained.path("refundedAmount").asInt()).isEqualTo(100000);
        assertThat(report().at("/cash/available").asInt()).isZero();
        assertThat(api(owner, "GET", fp + "/entries", null, 200).path("totalElements").asInt()).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"before-payment", "above-remainder", "future"})
    void invalidExpenseReturnPreservesPaymentProofAndFinancialHistory(String invalid) throws Exception {
        startPlan("SANDBOX");
        confirmCash(cash(100000, "income-" + UUID.randomUUID()));
        JsonNode expense = expenseAction(expenseAction(expense(30000, "CASH", 0), "SUBMIT"), "APPROVE");
        expense = payExpense(expense, "payment-" + UUID.randomUUID());
        JsonNode proof = proof(expense, "EXPENSE_RETURN", false);
        String occurred = invalid.equals("future")
                ? EventCollectionWindow.now().plusDays(1).withNano(0).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                : invalid.equals("before-payment") ? "2026-01-02T11:59:59" : "2026-01-03T12:00:00";
        ObjectNode body = action(expense, "RECORD_RETURN").put("proofId", proof.path("id").asLong())
                .put("amount", invalid.equals("above-remainder") ? 30001 : 10000)
                .put("reference", "rejected-" + UUID.randomUUID()).put("occurredAt", occurred);
        String path = fp + "/expenses/" + expense.path("id").asLong() + "/actions";
        assertFinanceFailure(reader, "POST", path, body, UUID.randomUUID().toString(), 403, null);
        assertFinanceFailure(owner, "POST", path, body, UUID.randomUUID().toString(),
                invalid.equals("future") ? 400 : 409,
                invalid.equals("future") ? "INVALID_EVENT_FINANCE_REQUEST" : "EVENT_FINANCE_INSUFFICIENT_FUNDS");
        assertThat(report().path("totalReturned").asInt()).isZero();
        assertThat(expenseCurrent(expense).path("state").asText()).isEqualTo("PAID");
    }

    @Test
    void exactTimeFullExpenseReturnKeepsAnotherApprovedReservationIntact() throws Exception {
        startPlan("SANDBOX");
        confirmCash(cash(100000, "income-" + UUID.randomUUID()));
        JsonNode expense = expenseAction(expenseAction(expense(30000, "CASH", 0), "SUBMIT"), "APPROVE");
        expense = payExpense(expense, "payment-" + UUID.randomUUID());
        JsonNode other = expenseAction(expenseAction(expense(20000, "CASH", 1), "SUBMIT"), "APPROVE");
        JsonNode proof = proof(expense, "EXPENSE_RETURN", false);
        ObjectNode body = action(expense, "RECORD_RETURN").put("proofId", proof.path("id").asLong())
                .put("amount", 30000).put("reference", "return-" + UUID.randomUUID())
                .put("occurredAt", "2026-01-02T12:00:00");
        String path = fp + "/expenses/" + expense.path("id").asLong() + "/actions";
        assertFinanceFailure(reader, "POST", path, body, UUID.randomUUID().toString(), 403, null);
        api(owner, "POST", path, body, 200);
        assertThat(expenseCurrent(other)).isEqualTo(other);
        assertThat(expenseCurrent(expense).path("returnedAmount").asInt()).isEqualTo(30000);
        assertThat(report().path("totalReturned").asInt()).isEqualTo(30000);
        assertThat(report().at("/cash/expenseReserved").asInt()).isEqualTo(20000);
        assertThat(report().at("/cash/available").asInt()).isEqualTo(80000);
    }

    @Test
    void bankExpenseCannotReuseDonationRefundReferenceAndFailedAttemptLeavesProofReusable() throws Exception {
        createPlan("LIVE");
        planAction("APPROVE", 200);
        JsonNode campaign = campaign(account(), financeEvent.getId());
        JsonNode donation = confirm(pending(reader, campaign, 100000), 100000, "incoming-" + UUID.randomUUID())
                .path("donation");
        JsonNode refund = refundRequest(donation, 10000);
        long refundId = refund.at("/entry/refundRequestId").asLong();
        donation = approve(refund.path("donation"), refundId, 10000).path("donation");
        JsonNode bankProof = proof(donation, "REFUND_TRANSFER", refundId);
        String reference = "outgoing-" + UUID.randomUUID();
        api(owner, "POST", dp(donation) + "/refund-requests/" + refundId + "/transfers",
                bankBody(donation, 10000, bankProof, reference).put("expectedRequestVersion", 1), 200);
        JsonNode expense = expenseAction(expenseAction(expense(30000, "BANK_TRANSFER", 0), "SUBMIT"), "APPROVE");
        JsonNode proof = proof(expense, "EXPENSE_PAYMENT", false);
        ObjectNode body = action(expense, "RECORD_PAYMENT").put("proofId", proof.path("id").asLong())
                .put("reference", reference).put("occurredAt", "2026-01-02T12:00:00");
        String path = fp + "/expenses/" + expense.path("id").asLong() + "/actions";
        assertFinanceFailure(reader, "POST", path, body, UUID.randomUUID().toString(), 403, null);
        assertFinanceFailure(owner, "POST", path, body, UUID.randomUUID().toString(),
                409, "EVENT_FINANCE_COMMAND_CONFLICT");
        assertThat(expenseCurrent(expense).path("state").asText()).isEqualTo("APPROVED");
        api(owner, "POST", path, body.deepCopy().put("reference", "unused-" + UUID.randomUUID()), 200);
        JsonNode paid = expenseCurrent(expense);
        assertThat(paid.path("state").asText()).isEqualTo("PAID");
        assertThat(report().at("/bank/expenseReserved").asInt()).isZero();
        assertThat(report().at("/bank/available").asInt()).isEqualTo(60000);
        assertThat(jdbc.queryForObject("select count(*) from event_finance_entries where proof_id=?",
                Long.class, proof.path("id").asLong())).isEqualTo(1);
    }

    @Test
    void duplicatePaymentReferenceRollsBackExpensePlanTouchAuditAndProofConsumption() throws Exception {
        startPlan("SANDBOX");
        confirmCash(cash(100000, "income-" + UUID.randomUUID()));
        JsonNode first = expenseAction(expenseAction(expense(20000, "CASH", 0), "SUBMIT"), "APPROVE");
        JsonNode second = expenseAction(expenseAction(expense(20000, "CASH", 1), "SUBMIT"), "APPROVE");
        String reference = "duplicate-" + UUID.randomUUID();
        payExpense(first, reference);
        JsonNode proof = proof(second, "EXPENSE_PAYMENT", false);
        JsonNode beforeAttempt = expenseCurrent(second);
        ObjectNode body = action(second, "RECORD_PAYMENT").put("proofId", proof.path("id").asLong())
                .put("reference", reference).put("occurredAt", "2026-01-02T12:00:00");
        String path = fp + "/expenses/" + second.path("id").asLong() + "/actions";
        assertFinanceFailure(reader, "POST", path, body, UUID.randomUUID().toString(), 403, null);
        assertFinanceFailure(owner, "POST", path, body, UUID.randomUUID().toString(),
                409, "EVENT_FINANCE_COMMAND_CONFLICT");
        assertThat(expenseCurrent(second)).isEqualTo(beforeAttempt);
        assertThat(report().at("/cash/expenseReserved").asInt()).isEqualTo(20000);
        api(owner, "POST", path, body.deepCopy().put("reference", "unique-" + UUID.randomUUID()), 200);
        assertThat(report().at("/cash/expenseReserved").asInt()).isZero();
        assertThat(report().at("/cash/available").asInt()).isEqualTo(60000);
        assertThat(api(owner, "GET", fp + "/entries", null, 200).path("totalElements").asInt()).isEqualTo(3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"expense", "progress"})
    void anotherEventsBudgetItemCannotBeUsedAndBothPlansRemainUnchanged(String command) throws Exception {
        startPlan("SANDBOX");
        String originalPath = fp;
        Event second = event(EventStatus.PUBLISHED, financeEvent.getStartTime(), financeEvent.getEndTime(), null, null);
        fp = base + "/" + second.getId() + "/finance";
        createPlan("SANDBOX");
        long foreignItem = plan().at("/items/0/id").asLong();
        fp = originalPath;
        String path = command.equals("expense") ? fp + "/expenses" : fp + "/plan/items/" + foreignItem + "/progress";
        String method = command.equals("expense") ? "POST" : "PATCH";
        Object body = command.equals("expense") ? expenseBody(10000, "CASH", 0).put("budgetItemId", foreignItem)
                : Map.of("expectedVersion", 0, "workState", "DONE");
        assertFinanceFailure(reader, method, path, body, UUID.randomUUID().toString(), 403, null);
        assertFinanceFailure(owner, method, path, body, UUID.randomUUID().toString(), 404, "RESOURCE_NOT_FOUND");
    }

    @Test
    void automaticClosureHistoryUsesSystemActorAndRepeatedProcessingAddsNoCommand() throws Exception {
        startPlan("SANDBOX");
        LocalDateTime cutoff = EventCollectionWindow.now().minusMinutes(1).withNano(0);
        api(owner, "PATCH", fp + "/plan/collection-deadline", Map.of("expectedVersion", plan().path("version").asLong(),
                "reason", "Synthetic cutoff", "closesAt", cutoff.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)), 200);
        collectionScheduler.processDue(cutoff);
        JsonNode history = api(owner, "GET", fp + "/history", null, 200).path("content");
        List<JsonNode> automatic = new ArrayList<>();
        history.forEach(row -> {
            if (row.path("operation").asText().startsWith("PLAN_AUTO_CLOSE:")) {
                automatic.add(row);
            }
        });
        assertThat(automatic).hasSize(1);
        assertThat(automatic.get(0).path("actorId").isNull()).isTrue();
        assertThat(automatic.get(0).path("actorName").isNull()).isTrue();
        assertThat(plan().path("state").asText()).isEqualTo("CLOSED");
        assertFinanceFailure(reader, "GET", fp + "/history", null, null, 403, null);
        var saved = financeSnapshot();
        collectionScheduler.processDue(cutoff);
        assertThat(financeSnapshot()).isEqualTo(saved);
    }

    private JsonNode payExpense(JsonNode expense, String reference) throws Exception {
        JsonNode proof = proof(expense, "EXPENSE_PAYMENT", false);
        api(owner, "POST", fp + "/expenses/" + expense.path("id").asLong() + "/actions",
                action(expense, "RECORD_PAYMENT").put("proofId", proof.path("id").asLong())
                        .put("reference", reference).put("occurredAt", "2026-01-02T12:00:00"), 200);
        return expenseCurrent(expense);
    }

    private void assertFinanceFailure(User caller, String method, String path, Object body, String key,
            int expectedStatus, String expectedCode) throws Exception {
        var before = financeSnapshot();
        FinanceResult response = finance(caller, method, path, body, key);
        assertThat(response.status()).as("%s %s", method, path).isEqualTo(expectedStatus);
        if (expectedCode != null) {
            assertThat(response.body().path("errorCode").asText()).isEqualTo(expectedCode);
        }
        assertThat(financeSnapshot()).as("Denied command preserves scoped rows, versions, proof and audit")
                .isEqualTo(before);
    }

    private Map<String, List<List<String>>> financeSnapshot() {
        Map<String, List<List<String>>> snapshot = new LinkedHashMap<>();
        snapshot.put("clan", financeRows("select * from clans where id=?", clan.getId()));
        snapshot.put("events", financeRows("select * from events where clan_id=? order by id", clan.getId()));
        snapshot.put("memberships", financeRows("select * from clan_memberships where clan_id=? order by id", clan.getId()));
        snapshot.put("plans", financeRows("select * from event_finance_plans where clan_id=? order by id", clan.getId()));
        for (String table : List.of("event_budget_items", "event_cash_contributions", "event_expenses",
                "event_finance_commands", "event_finance_entries", "event_finance_proof_uploads")) {
            snapshot.put(table, financeRows("select t.* from " + table
                    + " t join event_finance_plans p on p.id=t.plan_id where p.clan_id=? order by t.id", clan.getId()));
        }
        snapshot.put("campaigns", financeRows("select * from donation_campaigns where clan_id=? order by id", clan.getId()));
        snapshot.put("donations", financeRows("select * from donations where clan_id=? order by id", clan.getId()));
        snapshot.put("bank", financeRows("select b.* from donation_bank_transactions b join donations d on d.id=b.donation_id"
                + " where d.clan_id=? order by b.id", clan.getId()));
        return snapshot;
    }

    private List<List<String>> financeRows(String query, Object... arguments) {
        return jdbc.query(query, (rows, rowNumber) -> {
            List<String> values = new ArrayList<>();
            for (int index = 1; index <= rows.getMetaData().getColumnCount(); index++) {
                values.add(rows.getString(index));
            }
            return values;
        }, arguments);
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
