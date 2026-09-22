package com.company.project.service;

/** Claims obtained only after verification of Google's signed ID token. */
public record GoogleIdentity(String subject, String email, String fullName, String avatarUrl) {
}
