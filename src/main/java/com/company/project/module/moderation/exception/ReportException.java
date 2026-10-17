package com.company.project.module.moderation.exception;

import com.company.project.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class ReportException extends BusinessException {
    private ReportException(String code, String message, HttpStatus status) {
        super(code, message, status);
    }

    public static ReportException invalid() {
        return new ReportException("REPORT_INVALID_INPUT", "Invalid report request", HttpStatus.BAD_REQUEST);
    }

    public static ReportException unsupportedTarget() {
        return new ReportException("REPORT_UNSUPPORTED_TARGET", "Unsupported report target", HttpStatus.BAD_REQUEST);
    }

    public static ReportException unsupportedAction() {
        return new ReportException("REPORT_UNSUPPORTED_ACTION", "Unsupported report action", HttpStatus.BAD_REQUEST);
    }

    public static ReportException media() {
        return new ReportException("REPORT_INVALID_CONTENT_TYPE", "JSON content type required", HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    }

    public static ReportException forbidden() {
        return new ReportException("REPORT_REVIEW_FORBIDDEN", "Report management is unavailable for this account", HttpStatus.FORBIDDEN);
    }

    public static ReportException notFound() {
        return new ReportException("RESOURCE_NOT_FOUND", "Resource not found", HttpStatus.NOT_FOUND);
    }

    public static ReportException conflict(String suffix) {
        return new ReportException("REPORT_" + suffix, "Report operation conflicts with current state", HttpStatus.CONFLICT);
    }

    public static ReportException unavailable() {
        return new ReportException("REPORT_POLICY_UNAVAILABLE", "Report policy is unavailable", HttpStatus.SERVICE_UNAVAILABLE);
    }

    public static ReportException storeUnavailable() {
        return new ReportException("REPORT_STORE_UNAVAILABLE", "Report store is unavailable", HttpStatus.SERVICE_UNAVAILABLE);
    }

    public static ReportException quotaExceeded() {
        return new ReportException("REPORT_QUOTA_EXCEEDED", "Report request limit reached", HttpStatus.TOO_MANY_REQUESTS);
    }
}
