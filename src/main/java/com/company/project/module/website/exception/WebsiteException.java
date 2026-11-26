package com.company.project.module.website.exception;

import com.company.project.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class WebsiteException extends BusinessException {
    private WebsiteException(String code, String message, HttpStatus status) {
        super(code, message, status);
    }

    public static WebsiteException invalid() {
        return new WebsiteException("WEBSITE_INVALID_REQUEST", "Invalid website request", HttpStatus.BAD_REQUEST);
    }

    public static WebsiteException state() {
        return new WebsiteException("WEBSITE_STATE_CONFLICT", "Operation is unavailable in this state", HttpStatus.CONFLICT);
    }

    public static WebsiteException media() {
        return new WebsiteException("WEBSITE_INVALID_CONTENT_TYPE", "JSON content type required", HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    }

    public static WebsiteException version() {
        return new WebsiteException("WEBSITE_VERSION_CONFLICT", "Website version has changed", HttpStatus.CONFLICT);
    }

    public static WebsiteException duplicate(boolean clan) {
        return new WebsiteException(clan ? "WEBSITE_ALREADY_EXISTS" : "WEBSITE_SLUG_CONFLICT",
                "Website identity is unavailable", HttpStatus.CONFLICT);
    }

    public static WebsiteException postDuplicate() {
        return new WebsiteException("POST_SLUG_CONFLICT", "Post identity is unavailable", HttpStatus.CONFLICT);
    }

    public static WebsiteException themeDuplicate() {
        return new WebsiteException("WEBSITE_THEME_CODE_CONFLICT", "Theme code already exists", HttpStatus.CONFLICT);
    }

    public static WebsiteException unavailable() {
        return new WebsiteException("WEBSITE_SHARING_UNAVAILABLE", "Website sharing is unavailable", HttpStatus.SERVICE_UNAVAILABLE);
    }

    public static WebsiteException limited() {
        return new WebsiteException("WEBSITE_ACCESS_LIMIT", "Website access limit exceeded", HttpStatus.TOO_MANY_REQUESTS);
    }
}
