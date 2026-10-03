package com.company.project.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when the current user lacks permission. Maps to 403.
 * Custom type (no Spring Security dependency).
 */
public class AccessDeniedException extends BusinessException {

    public AccessDeniedException(String message) {
        super("ACCESS_DENIED", message, HttpStatus.FORBIDDEN);
    }
}

