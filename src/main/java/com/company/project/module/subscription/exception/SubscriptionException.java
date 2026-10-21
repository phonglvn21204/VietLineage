package com.company.project.module.subscription.exception;

import com.company.project.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class SubscriptionException extends BusinessException {
    private SubscriptionException(String code, String message, HttpStatus status) {
        super(code, message, status);
    }

    public static SubscriptionException invalid() {
        return new SubscriptionException("SUBSCRIPTION_INVALID_REQUEST", "Invalid subscription request", HttpStatus.BAD_REQUEST);
    }

    public static SubscriptionException unavailable() {
        return new SubscriptionException("SUBSCRIPTION_PLAN_UNAVAILABLE", "Subscription plan unavailable", HttpStatus.NOT_FOUND);
    }

    public static SubscriptionException missing() {
        return new SubscriptionException("SUBSCRIPTION_ORDER_NOT_FOUND", "Subscription order unavailable", HttpStatus.NOT_FOUND);
    }

    public static SubscriptionException version() {
        return new SubscriptionException("SUBSCRIPTION_VERSION_CONFLICT", "Subscription version changed", HttpStatus.CONFLICT);
    }

    public static SubscriptionException state() {
        return new SubscriptionException("SUBSCRIPTION_ORDER_STATE_CONFLICT", "Subscription order conflicts with current state", HttpStatus.CONFLICT);
    }

    public static SubscriptionException idempotency() {
        return new SubscriptionException("SUBSCRIPTION_IDEMPOTENCY_CONFLICT", "Idempotency key was used for another request", HttpStatus.CONFLICT);
    }

    public static SubscriptionException quota() {
        return new SubscriptionException("SUBSCRIPTION_QUOTA_EXCEEDED", "Subscription quota exceeded", HttpStatus.CONFLICT);
    }

    public static SubscriptionException payment() {
        return new SubscriptionException("SUBSCRIPTION_PAYMENT_UNAVAILABLE", "Subscription payment is unavailable", HttpStatus.SERVICE_UNAVAILABLE);
    }
}
