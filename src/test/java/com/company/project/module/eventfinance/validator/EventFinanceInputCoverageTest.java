package com.company.project.module.eventfinance.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.eventfinance.exception.EventFinanceException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.util.LinkedMultiValueMap;

class EventFinanceInputCoverageTest {
    private final EventFinanceInput input = new EventFinanceInput(new ObjectMapper());

    @Test
    void parsesPlanCashExpenseAndProgressRequests() {
        var plan = input.plan(
                "{\"expectedVersion\":3,\"name\":\"Budget\",\"purpose\":\"Memorial\","
                        + "\"environment\":\"LIVE\",\"items\":[{\"name\":\"Flowers\","
                        + "\"description\":\"White flowers\",\"quantity\":2,\"unitCost\":500,"
                        + "\"assigneeId\":7}]}",
                true);
        assertThat(plan.expectedVersion()).isEqualTo(3);
        assertThat(plan.items()).hasSize(1);
        assertThat(plan.items().get(0).unitCost()).isEqualByComparingTo("500");

        var cash = input.cash(
                "{\"expectedVersion\":1,\"donorId\":2,\"collectedById\":3,"
                        + "\"receiptNumber\":\"R-1\",\"amount\":1000,"
                        + "\"receivedAt\":\"2026-12-03T10:20:30\",\"note\":\"ok\"}");
        assertThat(cash.receivedAt()).isEqualTo(LocalDateTime.of(2026, 12, 3, 10, 20, 30));

        var expense = input.expense(
                "{\"expectedVersion\":1,\"budgetItemId\":4,\"description\":\"Print\","
                        + "\"payee\":\"Shop\",\"method\":\"BANK_TRANSFER\",\"amount\":2500}");
        assertThat(expense.amount()).isEqualByComparingTo("2500");

        assertThat(input.progress("{\"expectedVersion\":2,\"workState\":\"DONE\"}").workState())
                .isEqualTo("DONE");
        assertThat(input.version("{\"expectedVersion\":9}" )).isEqualTo(9);
    }

    @Test
    void parsesEveryActionShapeAndProofBinding() {
        assertThat(input.action(
                "{\"expectedVersion\":1,\"action\":\"APPROVE\",\"reason\":\"ok\"}",
                Set.of("APPROVE")).proofId()).isNull();
        assertThat(input.action(
                "{\"expectedVersion\":1,\"action\":\"CONFIRM\",\"reason\":\"ok\",\"proofId\":2}",
                Set.of("CONFIRM")).proofId()).isEqualTo(2);
        assertThat(input.action(
                "{\"expectedVersion\":1,\"action\":\"RECORD_PAYMENT\",\"reason\":\"ok\","
                        + "\"proofId\":2,\"reference\":\"REF\",\"occurredAt\":\"2026-12-03T10:20:30\"}",
                Set.of("RECORD_PAYMENT")).occurredAt()).isNotNull();
        assertThat(input.action(
                "{\"expectedVersion\":1,\"action\":\"REFUND\",\"reason\":\"ok\",\"proofId\":2,"
                        + "\"amount\":100,\"reference\":\"REF\",\"occurredAt\":\"2026-12-03T10:20:30\"}",
                Set.of("REFUND")).amount()).isEqualByComparingTo("100");

        assertThat(input.proof(
                "{\"expectedVersion\":1,\"purpose\":\"CASH_RECEIPT\",\"cashContributionId\":2,"
                        + "\"mime\":\"image/png\",\"sizeBytes\":8}").cashContributionId()).isEqualTo(2);
        assertThat(input.proof(
                "{\"expectedVersion\":1,\"purpose\":\"EXPENSE_PAYMENT\",\"expenseId\":3,"
                        + "\"mime\":\"application/pdf\",\"sizeBytes\":8}").expenseId()).isEqualTo(3);
    }

    @Test
    void validatesHeadersQueriesAndMalformedDates() {
        var headers = new HttpHeaders();
        headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
        headers.add("Idempotency-Key", "key-1");
        assertThat(input.key(headers, new LinkedMultiValueMap<>())).isEqualTo("key-1");
        input.json(headers, new LinkedMultiValueMap<>());

        var query = new LinkedMultiValueMap<String, String>();
        query.add("page", "2");
        query.add("size", "10");
        assertThat(input.page(query).getPageSize()).isEqualTo(10);
        input.noQuery(new LinkedMultiValueMap<>());

        assertThatThrownBy(() -> input.cash(
                "{\"expectedVersion\":1,\"donorId\":2,\"collectedById\":3,"
                        + "\"receiptNumber\":\"R-1\",\"amount\":1000,"
                        + "\"receivedAt\":\"2026-02-30T10:20:30\",\"note\":\"ok\"}"))
                .isInstanceOf(EventFinanceException.class);
        assertThatThrownBy(() -> input.json(new HttpHeaders(), new LinkedMultiValueMap<>()))
                .isInstanceOf(EventFinanceException.class);
        assertThatThrownBy(() -> input.key(headers, new LinkedMultiValueMap<>(java.util.Map.of("x", java.util.List.of("1")))))
                .isInstanceOf(EventFinanceException.class);
    }
}
