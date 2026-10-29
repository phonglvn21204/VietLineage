package com.company.project.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when a dependency outage makes the request unserviceable right now
 * (mail queue unavailable during forgot-password). Maps to 503 with a generic message
 * that never confirms whether an address exists.
 */
public class ServiceUnavailableException extends BusinessException {

    public ServiceUnavailableException(String message) {
        super("SERVICE_UNAVAILABLE", message, HttpStatus.SERVICE_UNAVAILABLE);
    }
}

