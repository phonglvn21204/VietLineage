package com.company.project.module.eventfinance.exception;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.response.ApiResponse;

import jakarta.persistence.OptimisticLockException;

import lombok.extern.slf4j.Slf4j;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

@Slf4j
@Order(0)
@RestControllerAdvice(basePackages = "com.company.project.module.eventfinance.controller")
public class EventFinanceExceptionHandler {
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> business(BusinessException error) {
        var body = ApiResponse.<Void>error(error.getHttpStatus().value(), error.getMessage());
        body.setErrorCode(error.getErrorCode());
        return ResponseEntity.status(error.getHttpStatus()).body(body);
    }

    @ExceptionHandler({
        HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<ApiResponse<Void>> invalid(Exception error) {
        return business(EventFinanceException.invalid());
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> media(Exception error) {
        return ResponseEntity.status(415)
                .body(ApiResponse.error(415, "JSON content type required"));
    }

    @ExceptionHandler({OptimisticLockException.class, OptimisticLockingFailureException.class})
    public ResponseEntity<ApiResponse<Void>> version(Exception error) {
        return business(EventFinanceException.version());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> integrity(DataIntegrityViolationException error) {
        Set<String> unique =
                Set.of(
                        "uk_finance_plan_event",
                        "uk_finance_budget_position",
                        "uk_finance_cash_receipt",
                        "uk_finance_command_key",
                        "uk_finance_proof_pending",
                        "uk_finance_entry_proof",
                        "uk_finance_entry_command",
                        "uk_finance_entry_reference");
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && "23505".equals(violation.getSQLState())
                    && violation.getConstraintName() != null
                    && knownUnique(violation.getConstraintName(), unique)) {
                return business(EventFinanceException.command());
            }
        }
        return failure(error);
    }

    private boolean knownUnique(String name, Set<String> known) {
        String normalized = name.replace("\"", "").toLowerCase(Locale.ROOT).split("\\s+", 2)[0];
        if (normalized.startsWith("public.")) {
            normalized = normalized.substring("public.".length());
        }
        if (known.contains(normalized)) {
            return true;
        }
        String actual = normalized;
        return known.stream()
                .anyMatch(key -> actual.matches(Pattern.quote(key) + "_index_[a-z0-9]+"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> failure(Exception error) {
        log.error("Event finance operation failed: type={}", error.getClass().getSimpleName());
        return ResponseEntity.internalServerError()
                .body(ApiResponse.error(500, "Internal server error"));
    }
}
