package com.company.project.module.restoration.exception;

import com.company.project.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class RestorationException extends BusinessException {
    public RestorationException(String code, HttpStatus status) {
        super(code, code.replace('_', ' '), status);
    }

    public static RestorationException invalid() {
        return new RestorationException("RESTORATION_INVALID_REQUEST", HttpStatus.BAD_REQUEST);
    }

    public static RestorationException missing() {
        return new RestorationException("RESTORATION_NOT_FOUND", HttpStatus.NOT_FOUND);
    }

    public static RestorationException conflict(String reason) {
        return new RestorationException("RESTORATION_" + reason, HttpStatus.CONFLICT);
    }

    public static RestorationException unavailable() {
        return new RestorationException("RESTORATION_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
    }

    public static RestorationException forbidden() {
        return new RestorationException("RESTORATION_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }
}
