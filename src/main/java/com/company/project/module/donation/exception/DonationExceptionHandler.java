package com.company.project.module.donation.exception;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.response.ApiResponse;
import com.company.project.module.donation.support.DonationConstraintViolation;
import jakarta.persistence.OptimisticLockException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.MethodParameter;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

@RestControllerAdvice(basePackages = "com.company.project.module.donation.controller")
@Order(0)
@Slf4j
public class DonationExceptionHandler implements ResponseBodyAdvice<Object> {
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> business(BusinessException ex) {
        ApiResponse<Void> body = ApiResponse.error(ex.getHttpStatus().value(), ex.getMessage());
        body.setErrorCode(ex.getErrorCode());
        return ResponseEntity.status(ex.getHttpStatus()).header(HttpHeaders.CACHE_CONTROL, "no-store").body(body);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiResponse<Void>> invalid(Exception ex) {
        return business(DonationException.invalidRequest());
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> mediaType(Exception ex) {
        return ResponseEntity.status(415).header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(ApiResponse.error(415, "JSON content type required"));
    }

    @ExceptionHandler({OptimisticLockingFailureException.class, OptimisticLockException.class})
    public ResponseEntity<ApiResponse<Void>> version(Exception ex) {
        return business(DonationException.versionConflict());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> integrity(DataIntegrityViolationException ex) {
        if (DonationConstraintViolation.financialConflict(ex)) {
            return business(DonationException.commandConflict());
        }
        if (DonationConstraintViolation.identityConflict(ex)) {
            return business(DonationException.stateConflict());
        }
        return failure(ex);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> failure(Exception ex) {
        log.error("Donation operation failed: type={}", ex.getClass().getSimpleName());
        return ResponseEntity.internalServerError().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(ApiResponse.error(500, "Internal server error"));
    }

    @Override
    public boolean supports(MethodParameter type, Class<? extends HttpMessageConverter<?>> converter) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter type, MediaType mediaType,
            Class<? extends HttpMessageConverter<?>> converter, ServerHttpRequest request, ServerHttpResponse response) {
        response.getHeaders().setCacheControl("no-store");
        return body;
    }
}
