package com.company.project.module.familytree.exception;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.response.ApiResponse;
import com.company.project.module.familytree.support.DuplicateReviewConstraints;

import jakarta.persistence.PersistenceException;

import lombok.extern.slf4j.Slf4j;

import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.sql.SQLException;
import java.util.List;
import java.util.Locale;

@RestControllerAdvice(basePackages = "com.company.project.module.familytree.controller")
@Order(0)
@Slf4j
public class GenealogyExceptionHandler {
    @ExceptionHandler(GenealogyException.class)
    public ResponseEntity<ApiResponse<Void>> business(GenealogyException ex) {
        ApiResponse<Void> body = ApiResponse.error(ex.getHttpStatus().value(), ex.getMessage());
        body.setErrorCode(ex.getErrorCode());
        log.warn("Genealogy business operation rejected: code={}", ex.getErrorCode());
        return ResponseEntity.status(ex.getHttpStatus()).body(body);
    }

    @ExceptionHandler({
        MethodArgumentTypeMismatchException.class,
        MissingServletRequestParameterException.class
    })
    public ResponseEntity<ApiResponse<Void>> invalid(Exception ex) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.error(400, "Invalid genealogy parameter"));
    }

    @ExceptionHandler({
        OptimisticLockingFailureException.class,
        PessimisticLockingFailureException.class
    })
    public ResponseEntity<ApiResponse<Void>> conflict(Exception ex) {
        ApiResponse<Void> body = ApiResponse.error(409, "Data has changed; reload and try again");
        body.setErrorCode("VERSION_CONFLICT");
        return ResponseEntity.status(409).body(body);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> constraint(DataIntegrityViolationException ex) {
        if (DuplicateReviewConstraints.recognized(ex)) {
            ApiResponse<Void> body =
                    ApiResponse.error(409, "Duplicate review conflicts with current data");
            body.setErrorCode("GENEALOGY_CONFLICT");
            return ResponseEntity.status(409).body(body);
        }
        Throwable cause = ex.getMostSpecificCause();
        if (cause instanceof SQLException sql
                && "23505".equals(sql.getSQLState())
                && List.of(
                                "uk_relationship_canonical",
                                "uk_accepted_biological_parent",
                                "uk_accepted_biological_pair",
                                "uk_member_account_tree",
                                "uk_member_name_value",
                                "uk_confirmed_user_tree",
                                "uk_confirmed_member",
                                "uk_sibling_order",
                                "uk_relationship_evidence",
                                "uk_final_proposal_review")
                        .stream()
                        .anyMatch(
                                n ->
                                        sql.getMessage() != null
                                                && sql.getMessage()
                                                        .toLowerCase(Locale.ROOT)
                                                        .contains(n))) {
            ApiResponse<Void> body =
                    ApiResponse.error(409, "Genealogy constraint conflicts with existing data");
            body.setErrorCode("GENEALOGY_CONFLICT");
            return ResponseEntity.status(409).body(body);
        }
        return databaseFailure(ex);
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ApiResponse<Void>> databaseFailure(DataAccessException ex) {
        return sanitizedDatabaseFailure(ex);
    }

    @ExceptionHandler(PersistenceException.class)
    public ResponseEntity<ApiResponse<Void>> persistenceFailure(PersistenceException ex) {
        return sanitizedDatabaseFailure(ex);
    }

    private ResponseEntity<ApiResponse<Void>> sanitizedDatabaseFailure(Exception ex) {
        Throwable cause = ex;
        while (cause.getCause() != null && cause.getCause() != cause) {
            if (cause instanceof BusinessException business) {
                var body =
                        ApiResponse.<Void>error(
                                business.getHttpStatus().value(), business.getMessage());
                body.setErrorCode(business.getErrorCode());
                return ResponseEntity.status(business.getHttpStatus()).body(body);
            }
            cause = cause.getCause();
        }
        if (cause instanceof GenealogyException business) {
            return business(business);
        }
        String state = cause instanceof SQLException sql ? sql.getSQLState() : "unavailable";
        if (List.of("23505", "23514", "40001", "40P01", "55P03").contains(state)) {
            var body =
                    ApiResponse.<Void>error(409, "Genealogy operation conflicts with current data");
            body.setErrorCode("GENEALOGY_CONFLICT");
            return ResponseEntity.status(409).body(body);
        }
        // SQL exception text/stack traces may include the failing private name, note, URL or
        // document key.
        log.error(
                "Genealogy database operation failed: type={}, SQLState={}",
                ex.getClass().getSimpleName(),
                state);
        return ResponseEntity.internalServerError()
                .body(ApiResponse.error(500, "Internal server error"));
    }
}
