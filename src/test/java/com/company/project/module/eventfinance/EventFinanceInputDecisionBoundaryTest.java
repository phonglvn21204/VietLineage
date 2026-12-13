package com.company.project.module.eventfinance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.eventfinance.exception.EventFinanceException;
import com.company.project.module.eventfinance.validator.EventFinanceInput;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class EventFinanceInputDecisionBoundaryTest {
    private final EventFinanceInput input = new EventFinanceInput(new ObjectMapper());

    @Test
    void budgetRevisionRejectsMissingWrongEmptyDuplicateAndOutOfRangeRows() {
        String prefix = "{\"expectedVersion\":0,\"reason\":\"reason\",";
        assertInvalid(() -> input.budgetRevision(prefix + "\"items\":null}"));
        assertInvalid(() -> input.budgetRevision(prefix + "\"items\":[]}"));
        assertInvalid(() -> input.budgetRevision(prefix + "\"items\":{} }"));
        assertInvalid(() -> input.budgetRevision(prefix + "\"items\":[{\"id\":1,\"quantity\":0,\"unitCost\":1}]}"));
        assertInvalid(() -> input.budgetRevision(prefix + "\"items\":[{\"id\":1,\"quantity\":1000001,\"unitCost\":1}]}"));
        assertInvalid(() -> input.budgetRevision(prefix + "\"items\":[{\"id\":1,\"quantity\":1,\"unitCost\":1},{\"id\":1,\"quantity\":2,\"unitCost\":1}]}"));
    }

    @Test
    void budgetRevisionAcceptsOptionalNewItemsAndRejectsWrongShape() {
        var revision = input.budgetRevision("""
                {"expectedVersion":0,"reason":"reason","items":[{"id":1,"quantity":1,"unitCost":0}],
                 "newItems":[{"name":"new","description":null,"quantity":1,"unitCost":1,"assigneeId":null}]}
                """);
        assertThat(revision.items()).hasSize(1);
        assertThat(revision.newItems()).hasSize(1);
        assertInvalid(() -> input.budgetRevision("""
                {"expectedVersion":0,"reason":"reason","items":[{"id":1,"quantity":1,"unitCost":1}],"newItems":{}}
                """));
    }

    @Test
    void proofRequiresExactlyOneTargetMatchingPurposeFamily() {
        var cash = input.proof("""
                {"expectedVersion":0,"purpose":"CASH_RECEIPT","cashContributionId":1,"expenseId":null,
                 "mime":"image/png","sizeBytes":1}
                """);
        assertThat(cash.cashContributionId()).isEqualTo(1L);
        var expense = input.proof("""
                {"expectedVersion":0,"purpose":"EXPENSE_PAYMENT","cashContributionId":null,"expenseId":2,
                 "mime":"application/pdf","sizeBytes":1}
                """);
        assertThat(expense.expenseId()).isEqualTo(2L);

        assertInvalid(() -> input.proof("""
                {"expectedVersion":0,"purpose":"CASH_RECEIPT","cashContributionId":null,"expenseId":1,
                 "mime":"image/png","sizeBytes":1}
                """));
        assertInvalid(() -> input.proof("""
                {"expectedVersion":0,"purpose":"EXPENSE_PAYMENT","cashContributionId":1,"expenseId":2,
                 "mime":"image/png","sizeBytes":1}
                """));
    }

    @Test
    void readAndObjectRejectNullOversizeNonobjectUnknownDuplicateAndTrailingInput() {
        assertInvalid(() -> input.read(null, java.util.Set.of("x")));
        assertInvalid(() -> input.read("x".repeat(32769), java.util.Set.of("x")));
        assertInvalid(() -> input.read("[]", java.util.Set.of("x")));
        assertInvalid(() -> input.read("{\"y\":1}", java.util.Set.of("x")));
        assertInvalid(() -> input.read("{\"x\":1,\"x\":2}", java.util.Set.of("x")));
        assertInvalid(() -> input.read("{\"x\":1}{}", java.util.Set.of("x")));
        assertThat(input.read("{\"x\":1}", java.util.Set.of("x")).path("x").asInt()).isEqualTo(1);
    }

    private void assertInvalid(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(EventFinanceException.class);
    }
}
