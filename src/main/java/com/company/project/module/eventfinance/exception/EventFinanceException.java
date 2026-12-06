package com.company.project.module.eventfinance.exception;

import com.company.project.common.exception.BusinessException;

import org.springframework.http.HttpStatus;

public final class EventFinanceException extends BusinessException {
    private EventFinanceException(String code, String message, HttpStatus status) {
        super(code, message, status);
    }

    public static EventFinanceException invalid() {
        return new EventFinanceException(
                "INVALID_EVENT_FINANCE_REQUEST",
                "Invalid event finance request",
                HttpStatus.BAD_REQUEST);
    }

    public static EventFinanceException conflict() {
        return new EventFinanceException(
                "EVENT_FINANCE_STATE_CONFLICT",
                "Event finance state does not allow this operation",
                HttpStatus.CONFLICT);
    }

    public static EventFinanceException version() {
        return new EventFinanceException(
                "EVENT_FINANCE_VERSION_CONFLICT",
                "Event finance changed; reload before retrying",
                HttpStatus.CONFLICT);
    }

    public static EventFinanceException command() {
        return new EventFinanceException(
                "EVENT_FINANCE_COMMAND_CONFLICT",
                "Event finance command or reference already exists",
                HttpStatus.CONFLICT);
    }

    public static EventFinanceException funds() {
        return new EventFinanceException(
                "EVENT_FINANCE_INSUFFICIENT_FUNDS",
                "Insufficient uncommitted funds in this source",
                HttpStatus.CONFLICT);
    }

    public static EventFinanceException eventEndRequired() {
        return new EventFinanceException("EVENT_FINANCE_EVENT_END_REQUIRED",
                "An event end time is required for settlement", HttpStatus.CONFLICT);
    }

    public static EventFinanceException collectionEnded() {
        return new EventFinanceException("EVENT_FINANCE_COLLECTION_ENDED",
                "The event collection deadline has passed", HttpStatus.CONFLICT);
    }

    public static EventFinanceException budget() {
        return new EventFinanceException(
                "EVENT_FINANCE_BUDGET_EXCEEDED",
                "Expense exceeds the approved budget item",
                HttpStatus.CONFLICT);
    }

    public static EventFinanceException proof() {
        return new EventFinanceException(
                "EVENT_FINANCE_PROOF_REQUIRED",
                "A verified, unused proof for this operation is required",
                HttpStatus.CONFLICT);
    }

    public static EventFinanceException storage() {
        return new EventFinanceException(
                "EVENT_FINANCE_STORAGE_UNAVAILABLE",
                "Private financial evidence storage is unavailable",
                HttpStatus.SERVICE_UNAVAILABLE);
    }
}
