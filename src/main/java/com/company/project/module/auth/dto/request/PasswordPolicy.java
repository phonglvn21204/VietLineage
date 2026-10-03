package com.company.project.module.auth.dto.request;

import com.company.project.module.user.dto.request.CreateUserRequest;

/**
 * Shared password policy (single source of truth). Referenced by
 * {@link CreateUserRequest} and {@link ChangePasswordRequest} so the
 * rule is not copy-pasted across DTOs.
 */
public final class PasswordPolicy {

    private PasswordPolicy() {
    }

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 100;

    public static final String PATTERN =
            "^(?=.*[A-Z])(?=.*[a-z])(?=.*\\d).*$";

    public static final String MESSAGE =
            "Password must contain at least one uppercase letter, one lowercase letter and one digit";
}

