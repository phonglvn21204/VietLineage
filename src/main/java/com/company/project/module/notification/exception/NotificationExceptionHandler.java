package com.company.project.module.notification.exception;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.response.ApiResponse;
import jakarta.persistence.OptimisticLockException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.MethodParameter;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import java.sql.SQLException;

@RestControllerAdvice(basePackages = "com.company.project.module.notification.controller")
@Order(0)
@Slf4j
public class NotificationExceptionHandler implements ResponseBodyAdvice<Object> {
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> business(BusinessException ex) {
        log.warn("Notification operation rejected: code={}", ex.getErrorCode());
        ApiResponse<Void> body = ApiResponse.error(ex.getHttpStatus().value(), ex.getMessage());
        body.setErrorCode(ex.getErrorCode());
        return ResponseEntity.status(ex.getHttpStatus()).header(HttpHeaders.CACHE_CONTROL, "no-store").body(body);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiResponse<Void>> invalid(Exception ex) {
        return business(NotificationException.invalidRequest());
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> unsupportedMediaType(HttpMediaTypeNotSupportedException ex) {
        return ResponseEntity.status(415).header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(ApiResponse.error(415, "JSON content type required"));
    }

    @ExceptionHandler({OptimisticLockingFailureException.class, OptimisticLockException.class})
    public ResponseEntity<ApiResponse<Void>> conflict(Exception ex) {
        return business(NotificationException.versionConflict());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> failure(Exception ex) {
        Throwable cause = ex instanceof DataAccessException data ? data.getMostSpecificCause() : ex.getCause();
        String state = cause instanceof SQLException sql ? sql.getSQLState() : "unavailable";
        log.error("Notification operation failed: type={}, SQLState={}", ex.getClass().getSimpleName(), state);
        return ResponseEntity.internalServerError().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(ApiResponse.error(500, "Internal server error"));
    }

    @Override
    public boolean supports(MethodParameter type, Class<? extends HttpMessageConverter<?>> converter) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(
            Object body, MethodParameter type, MediaType mediaType,
            Class<? extends HttpMessageConverter<?>> converter, ServerHttpRequest request, ServerHttpResponse response) {
        response.getHeaders().setCacheControl("no-store");
        return body;
    }
}
