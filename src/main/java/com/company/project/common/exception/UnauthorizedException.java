package com.company.project.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown on authentication failures. Maps to 401.
 */
public class UnauthorizedException extends BusinessException {

    public UnauthorizedException(String message) {
        super("UNAUTHORIZED", message, HttpStatus.UNAUTHORIZED);
    }
}

