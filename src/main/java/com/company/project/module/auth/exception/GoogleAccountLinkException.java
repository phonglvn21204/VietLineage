package com.company.project.module.auth.exception;

import com.company.project.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public final class GoogleAccountLinkException extends BusinessException {
    private GoogleAccountLinkException(String errorCode, String message, HttpStatus status) {
        super(errorCode, message, status);
    }

    public static GoogleAccountLinkException required() {
        return new GoogleAccountLinkException("GOOGLE_ACCOUNT_LINK_REQUIRED",
                "Confirm your VietLineage password to link your Google account", HttpStatus.CONFLICT);
    }

    public static GoogleAccountLinkException alreadyLinked() {
        return new GoogleAccountLinkException("GOOGLE_ACCOUNT_ALREADY_LINKED",
                "This Google account or VietLineage account is already linked to a different account",
                HttpStatus.CONFLICT);
    }

    public static GoogleAccountLinkException invalidPassword() {
        return new GoogleAccountLinkException("GOOGLE_LINK_INVALID_PASSWORD",
                "Invalid email or password", HttpStatus.UNAUTHORIZED);
    }
}
