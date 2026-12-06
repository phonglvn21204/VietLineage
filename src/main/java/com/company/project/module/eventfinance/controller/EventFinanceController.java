package com.company.project.module.eventfinance.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.eventfinance.dto.response.EventFinanceResponses;
import com.company.project.module.eventfinance.service.EventFinanceProofService;
import com.company.project.module.eventfinance.service.EventFinanceReportService;
import com.company.project.module.eventfinance.service.EventFinanceService;
import com.company.project.module.eventfinance.validator.EventFinanceInput;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/clans/{clanId}/events/{eventId}/finance")
public class EventFinanceController {
    private final EventFinanceService service;
    private final EventFinanceReportService reports;
    private final EventFinanceProofService proofs;
    private final EventFinanceInput input;

    @GetMapping("/cash-contributions/me")
    public ApiResponse<PageResponse<EventFinanceResponses.Cash>> cashMine(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.cashMine(caller, clanId, eventId, input.page(query)));
    }

    @GetMapping("/expenses/{expenseId}")
    public ApiResponse<EventFinanceResponses.Expense> expense(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @PathVariable Long expenseId,
            @RequestParam MultiValueMap<String, String> query) {
        input.noQuery(query);
        return ApiResponse.success(service.expense(caller, clanId, eventId, expenseId));
    }

    @GetMapping("/history")
    public ApiResponse<PageResponse<EventFinanceResponses.Audit>> history(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.history(caller, clanId, eventId, input.page(query)));
    }

    @PostMapping(value = "/plan", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<EventFinanceResponses.Command> createPlan(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @RequestHeader HttpHeaders headers,
            @RequestBody String raw,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.created(
                service.createPlan(
                        caller,
                        clanId,
                        eventId,
                        input.key(headers, query),
                        input.plan(raw, false)));
    }

    @PutMapping(value = "/plan", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<EventFinanceResponses.Command> updatePlan(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @RequestHeader HttpHeaders headers,
            @RequestBody String raw,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(
                service.updatePlan(
                        caller, clanId, eventId, input.key(headers, query), input.plan(raw, true)));
    }

    @PostMapping(value = "/plan/actions", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<EventFinanceResponses.Command> planAction(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @RequestHeader HttpHeaders headers,
            @RequestBody String raw,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(
                service.planAction(
                        caller,
                        clanId,
                        eventId,
                        input.key(headers, query),
                        input.action(raw, Set.of("APPROVE", "OPEN", "CLOSE", "SETTLE"))));
    }

    @PatchMapping(value = "/plan/budget", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<EventFinanceResponses.Command> reviseBudget(
            @AuthenticationPrincipal Long caller, @PathVariable Long clanId, @PathVariable Long eventId,
            @RequestHeader HttpHeaders headers, @RequestBody String raw,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.reviseBudget(caller, clanId, eventId,
                input.key(headers, query), input.budgetRevision(raw)));
    }

    @PatchMapping(value = "/plan/collection-deadline", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<EventFinanceResponses.Command> collectionDeadline(
            @AuthenticationPrincipal Long caller, @PathVariable Long clanId, @PathVariable Long eventId,
            @RequestHeader HttpHeaders headers, @RequestBody String raw,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.collectionDeadline(caller, clanId, eventId,
                input.key(headers, query), input.collectionDeadline(raw)));
    }

    @PatchMapping(
            value = "/plan/items/{itemId}/progress",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<EventFinanceResponses.Command> progress(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @PathVariable Long itemId,
            @RequestHeader HttpHeaders headers,
            @RequestBody String raw,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(
                service.progress(
                        caller,
                        clanId,
                        eventId,
                        itemId,
                        input.key(headers, query),
                        input.progress(raw)));
    }

    @GetMapping("/plan")
    public ApiResponse<EventFinanceResponses.Plan> plan(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @RequestParam MultiValueMap<String, String> query) {
        input.noQuery(query);
        return ApiResponse.success(service.plan(caller, clanId, eventId));
    }

    @PostMapping(value = "/cash-contributions", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<EventFinanceResponses.Command> createCash(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @RequestHeader HttpHeaders headers,
            @RequestBody String raw,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.created(
                service.createCash(
                        caller, clanId, eventId, input.key(headers, query), input.cash(raw)));
    }

    @GetMapping("/cash-contributions")
    public ApiResponse<PageResponse<EventFinanceResponses.Cash>> cashList(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.cashList(caller, clanId, eventId, input.page(query)));
    }

    @GetMapping("/cash-contributions/{cashId}")
    public ApiResponse<EventFinanceResponses.Cash> cash(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @PathVariable Long cashId,
            @RequestParam MultiValueMap<String, String> query) {
        input.noQuery(query);
        return ApiResponse.success(service.cash(caller, clanId, eventId, cashId));
    }

    @PostMapping(
            value = "/cash-contributions/{cashId}/actions",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<EventFinanceResponses.Command> cashAction(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @PathVariable Long cashId,
            @RequestHeader HttpHeaders headers,
            @RequestBody String raw,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(
                service.cashAction(
                        caller,
                        clanId,
                        eventId,
                        cashId,
                        input.key(headers, query),
                        input.action(raw, Set.of("CONFIRM", "REJECT", "REFUND"))));
    }

    @PostMapping(value = "/expenses", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<EventFinanceResponses.Command> createExpense(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @RequestHeader HttpHeaders headers,
            @RequestBody String raw,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.created(
                service.createExpense(
                        caller, clanId, eventId, input.key(headers, query), input.expense(raw)));
    }

    @PutMapping(value = "/expenses/{expenseId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<EventFinanceResponses.Command> updateExpense(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @PathVariable Long expenseId,
            @RequestHeader HttpHeaders headers,
            @RequestBody String raw,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(
                service.updateExpense(
                        caller,
                        clanId,
                        eventId,
                        expenseId,
                        input.key(headers, query),
                        input.expense(raw)));
    }

    @GetMapping("/expenses")
    public ApiResponse<PageResponse<EventFinanceResponses.Expense>> expenses(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.expenses(caller, clanId, eventId, input.page(query)));
    }

    @PostMapping(
            value = "/expenses/{expenseId}/actions",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<EventFinanceResponses.Command> expenseAction(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @PathVariable Long expenseId,
            @RequestHeader HttpHeaders headers,
            @RequestBody String raw,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(
                service.expenseAction(
                        caller,
                        clanId,
                        eventId,
                        expenseId,
                        input.key(headers, query),
                        input.action(
                                raw,
                                Set.of(
                                        "SUBMIT",
                                        "APPROVE",
                                        "REJECT",
                                        "CANCEL",
                                        "RECORD_PAYMENT",
                                        "RECORD_RETURN"))));
    }

    @GetMapping("/entries")
    public ApiResponse<PageResponse<EventFinanceResponses.Entry>> entries(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.entries(caller, clanId, eventId, input.page(query)));
    }

    @GetMapping("/report")
    public ApiResponse<EventFinanceResponses.Report> report(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @RequestParam MultiValueMap<String, String> query) {
        input.noQuery(query);
        return ApiResponse.success(reports.report(caller, clanId, eventId));
    }

    @GetMapping("/contributions")
    public ApiResponse<PageResponse<EventFinanceResponses.Contribution>> contributions(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(
                reports.contributions(caller, clanId, eventId, input.page(query)));
    }

    @PostMapping(value = "/proof-uploads", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<EventFinanceResponses.Upload> reserveProof(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @RequestHeader HttpHeaders headers,
            @RequestBody String raw,
            @RequestParam MultiValueMap<String, String> query) {
        input.json(headers, query);
        return ApiResponse.created(proofs.reserve(caller, clanId, eventId, input.proof(raw)));
    }

    @PostMapping(
            value = "/proof-uploads/{ticketId}/finalize",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<EventFinanceResponses.Proof> finishProof(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @PathVariable Long ticketId,
            @RequestHeader HttpHeaders headers,
            @RequestBody String raw,
            @RequestParam MultiValueMap<String, String> query) {
        input.json(headers, query);
        return ApiResponse.success(
                proofs.finish(caller, clanId, eventId, ticketId, input.version(raw)));
    }

    @GetMapping("/proofs/{proofId}/download")
    public ApiResponse<PrivateMediaFileResponse> downloadProof(
            @AuthenticationPrincipal Long caller,
            @PathVariable Long clanId,
            @PathVariable Long eventId,
            @PathVariable Long proofId,
            @RequestParam MultiValueMap<String, String> query) {
        input.noQuery(query);
        return ApiResponse.success(proofs.download(caller, clanId, eventId, proofId));
    }
}
