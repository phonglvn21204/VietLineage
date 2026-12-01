package com.company.project.module.website.exception;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.response.ApiResponse;
import com.company.project.module.website.support.WebsiteConstraintViolation;
import jakarta.persistence.OptimisticLockException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(basePackages = "com.company.project.module.website.controller")
@Order(0)
@Slf4j
public class WebsiteExceptionHandler {
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> denied(AccessDeniedException ex) {
        return ResponseEntity.status(403).body(ApiResponse.error(403, "Access denied"));
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> business(BusinessException ex) {
        if (ex.getHttpStatus().is4xxClientError()) {
            log.warn("Website client rejection: status={} code={}", ex.getHttpStatus().value(), ex.getErrorCode());
        }
        ApiResponse<Void> body = ApiResponse.error(ex.getHttpStatus().value(), ex.getMessage());
        body.setErrorCode(ex.getErrorCode());
        return ResponseEntity.status(ex.getHttpStatus()).body(body);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiResponse<Void>> invalid(Exception ex) {
        log.warn("Website request binding rejected: type={}", ex.getClass().getSimpleName());
        return business(WebsiteException.invalid());
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> media(Exception ex) {
        return ResponseEntity.status(415).body(ApiResponse.error(415, "JSON content type required"));
    }

    @ExceptionHandler({OptimisticLockingFailureException.class, OptimisticLockException.class})
    public ResponseEntity<ApiResponse<Void>> version(Exception ex) {
        return business(WebsiteException.version());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> integrity(DataIntegrityViolationException ex) {
        String name = WebsiteConstraintViolation.uniqueName(ex);
        if (name != null) {
            if ("uk_website_themes_code".equals(name)) {
                return business(WebsiteException.themeDuplicate());
            }
            if ("uk_posts_website_slug".equals(name)) {
                return business(WebsiteException.postDuplicate());
            }
            return business(WebsiteException.duplicate("uk_clan_websites_clan".equals(name)));
        }
        return failure(ex);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> failure(Exception ex) {
        log.error("Website operation failed: type={}", ex.getClass().getSimpleName());
        ApiResponse<Void> body = ApiResponse.error(500, "Internal server error");
        body.setErrorCode("WEBSITE_INTERNAL_ERROR");
        return ResponseEntity.internalServerError().body(body);
    }
}
