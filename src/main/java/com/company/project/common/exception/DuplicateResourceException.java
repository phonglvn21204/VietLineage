package com.company.project.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown on unique-constraint / duplicate violations. Maps to 409.
 */
public class DuplicateResourceException extends BusinessException {

    public DuplicateResourceException(String message) {
        super("DUPLICATE_RESOURCE", message, HttpStatus.CONFLICT);
    }
}

