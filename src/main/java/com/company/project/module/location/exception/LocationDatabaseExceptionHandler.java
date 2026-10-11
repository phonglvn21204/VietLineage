package com.company.project.module.location.exception;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.location.controller.LocationController;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.sql.SQLException;

@Slf4j
@Order(0)
@RestControllerAdvice(assignableTypes = LocationController.class)
public class LocationDatabaseExceptionHandler {
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> databaseFailure(DataIntegrityViolationException error) {
        String state = "unknown";
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql) {
                state = sql.getSQLState();
                break;
            }
        }
        log.error("Location database failure: type={}, SQLState={}", error.getClass().getSimpleName(), state);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error(500, "Internal server error"));
    }
}
