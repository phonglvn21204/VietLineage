package com.company.project.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown for programmatic validation failures. Maps to 400.
 * Bean-validation failures are handled separately via MethodArgumentNotValidException.
 */
public class ValidationException extends BusinessException {

    public ValidationException(String message) {
        super("VALIDATION_ERROR", message, HttpStatus.BAD_REQUEST);
    }
}

