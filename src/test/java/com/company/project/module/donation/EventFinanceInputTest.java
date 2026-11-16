package com.company.project.module.donation;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.eventfinance.exception.EventFinanceException;
import com.company.project.module.eventfinance.validator.EventFinanceInput;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.util.LinkedMultiValueMap;

import java.util.Set;

class EventFinanceInputTest {
    private final EventFinanceInput input = new EventFinanceInput(new ObjectMapper());

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1.5", "1000001", "999999999999999999999999999999"})
    void invalidQuantitiesCannotEnterTheBudget(String quantity) {
        assertThatThrownBy(
                        () ->
                                input.plan(
                                        "{\"name\":\"Test\",\"purpose\":\"Test\",\"environment\":\"SANDBOX\","
                                            + "\"items\":[{\"name\":\"Test\",\"quantity\":"
                                                + quantity
                                                + ",\"unitCost\":1}]}",
                                        false))
                .isInstanceOf(EventFinanceException.class);
    }

    @Test
    void overflowingBudgetAndDuplicateOrUnknownFieldsAreRejected() {
        assertThatThrownBy(
                        () ->
                                input.plan(
                                        "{\"name\":\"Test\",\"purpose\":\"Test\",\"environment\":\"SANDBOX\","
                                            + "\"items\":[{\"name\":\"Test\",\"quantity\":1000000,\"unitCost\":999999999999}]}",
                                        false))
                .isInstanceOf(EventFinanceException.class);
        assertThatThrownBy(
                        () ->
                                input.read(
                                        "{\"expectedVersion\":0,\"expectedVersion\":1}",
                                        Set.of("expectedVersion")))
                .isInstanceOf(EventFinanceException.class);
        assertThatThrownBy(
                        () ->
                                input.progress(
                                        "{\"expectedVersion\":0,\"workState\":\"DONE\",\"budgetTotal\":1}"))
                .isInstanceOf(EventFinanceException.class);
    }

    @Test
    void proofMustBindExactlyOneTargetAndItsPurpose() {
        assertThatThrownBy(
                        () ->
                                input.proof(
                                        "{\"expectedVersion\":0,\"purpose\":\"CASH_RECEIPT\","
                                            + "\"cashContributionId\":1,\"expenseId\":2,\"mime\":\"image/png\",\"sizeBytes\":8}"))
                .isInstanceOf(EventFinanceException.class);
        assertThatThrownBy(
                        () ->
                                input.proof(
                                        "{\"expectedVersion\":0,\"purpose\":\"EXPENSE_PAYMENT\","
                                            + "\"cashContributionId\":1,\"mime\":\"image/png\",\"sizeBytes\":8}"))
                .isInstanceOf(EventFinanceException.class);
    }

    @Test
    void approvalCannotSmugglePaymentFieldsOrClientSelectedState() {
        assertThatThrownBy(
                        () ->
                                input.action(
                                        "{\"expectedVersion\":0,\"action\":\"APPROVE\","
                                                + "\"reason\":\"Test\",\"proofId\":1}",
                                        Set.of("APPROVE")))
                .isInstanceOf(EventFinanceException.class);
        assertThatThrownBy(
                        () ->
                                input.action(
                                        "{\"expectedVersion\":0,\"action\":\"PAID\",\"reason\":\"Test\"}",
                                        Set.of("APPROVE")))
                .isInstanceOf(EventFinanceException.class);
    }

    @Test
    void paginationBoundsAndRepeatedParametersAreEnforced() {
        var query = new LinkedMultiValueMap<String, String>();
        query.add("page", "2147483647");
        query.add("size", "100");
        assertThatThrownBy(() -> input.page(query)).isInstanceOf(EventFinanceException.class);
        query.clear();
        query.add("size", "10");
        query.add("size", "20");
        assertThatThrownBy(() -> input.page(query)).isInstanceOf(EventFinanceException.class);
    }
}
