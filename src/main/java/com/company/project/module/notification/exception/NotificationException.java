package com.company.project.module.notification.exception;

import com.company.project.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class NotificationException extends BusinessException {
    private NotificationException(String code, String message, HttpStatus status) {
        super(code, message, status);
    }

    public static NotificationException invalidRequest() {
        return new NotificationException("INVALID_NOTIFICATION_REQUEST", "Invalid notification request", HttpStatus.BAD_REQUEST);
    }

    public static NotificationException unsupportedChannel() {
        return new NotificationException("UNSUPPORTED_NOTIFICATION_CHANNEL", "Only IN_APP reminders are supported", HttpStatus.BAD_REQUEST);
    }

    public static NotificationException versionConflict() {
        return new NotificationException("NOTIFICATION_RULE_VERSION_CONFLICT", "Rule has changed; reload and try again", HttpStatus.CONFLICT);
    }

    public static NotificationException notFound() {
        return new NotificationException("NOTIFICATION_NOT_FOUND", "Notification resource not found", HttpStatus.NOT_FOUND);
    }
}
