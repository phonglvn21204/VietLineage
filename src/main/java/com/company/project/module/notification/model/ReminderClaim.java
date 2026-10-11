package com.company.project.module.notification.model;

/** Internal capability; never serialize claim tokens through an HTTP API. */
public record ReminderClaim(Long jobId, String token) {
}
