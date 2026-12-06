package com.company.project.module.eventfinance.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.eventfinance.dto.request.EventFinanceRequests;
import com.company.project.module.eventfinance.dto.response.EventFinanceResponses;

import org.springframework.data.domain.Pageable;

public interface EventFinanceService {
    EventFinanceResponses.Command createPlan(
            Long caller, Long clan, Long event, String key, EventFinanceRequests.Plan request);

    EventFinanceResponses.Command updatePlan(
            Long caller, Long clan, Long event, String key, EventFinanceRequests.Plan request);

    EventFinanceResponses.Command reviseBudget(Long caller, Long clan, Long event, String key,
            EventFinanceRequests.BudgetRevision request);

    EventFinanceResponses.Command collectionDeadline(Long caller, Long clan, Long event, String key,
            EventFinanceRequests.CollectionDeadline request);

    EventFinanceResponses.Command planAction(
            Long caller, Long clan, Long event, String key, EventFinanceRequests.Action request);

    EventFinanceResponses.Plan plan(Long caller, Long clan, Long event);

    EventFinanceResponses.Command progress(
            Long caller,
            Long clan,
            Long event,
            Long item,
            String key,
            EventFinanceRequests.Progress request);

    EventFinanceResponses.Command createCash(
            Long caller, Long clan, Long event, String key, EventFinanceRequests.Cash request);

    EventFinanceResponses.Command cashAction(
            Long caller,
            Long clan,
            Long event,
            Long cash,
            String key,
            EventFinanceRequests.Action request);

    EventFinanceResponses.Cash cash(Long caller, Long clan, Long event, Long cash);

    PageResponse<EventFinanceResponses.Cash> cashList(
            Long caller, Long clan, Long event, Pageable page);

    PageResponse<EventFinanceResponses.Cash> cashMine(
            Long caller, Long clan, Long event, Pageable page);

    EventFinanceResponses.Command createExpense(
            Long caller, Long clan, Long event, String key, EventFinanceRequests.Expense request);

    EventFinanceResponses.Command updateExpense(
            Long caller,
            Long clan,
            Long event,
            Long expense,
            String key,
            EventFinanceRequests.Expense request);

    EventFinanceResponses.Command expenseAction(
            Long caller,
            Long clan,
            Long event,
            Long expense,
            String key,
            EventFinanceRequests.Action request);

    PageResponse<EventFinanceResponses.Expense> expenses(
            Long caller, Long clan, Long event, Pageable page);

    EventFinanceResponses.Expense expense(Long caller, Long clan, Long event, Long expense);

    PageResponse<EventFinanceResponses.Entry> entries(
            Long caller, Long clan, Long event, Pageable page);

    PageResponse<EventFinanceResponses.Audit> history(
            Long caller, Long clan, Long event, Pageable page);
}
