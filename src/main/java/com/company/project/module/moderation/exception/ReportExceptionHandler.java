package com.company.project.module.moderation.exception;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.response.ApiResponse;
import com.company.project.module.moderation.support.ReportConstraintViolation;
import jakarta.persistence.OptimisticLockException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(basePackages = "com.company.project.module.moderation.controller")
@Order(0)
@Slf4j
public class ReportExceptionHandler {
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> business(BusinessException error) {
        ApiResponse<Void> body = ApiResponse.error(error.getHttpStatus().value(), error.getMessage());
        body.setErrorCode(error.getErrorCode());
        return ResponseEntity.status(error.getHttpStatus()).body(body);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiResponse<Void>> invalid(Exception error) {
        return business(ReportException.invalid());
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> media(Exception error) {
        return business(ReportException.media());
    }

    @ExceptionHandler({OptimisticLockException.class, OptimisticLockingFailureException.class})
    public ResponseEntity<ApiResponse<Void>> version(Exception error) {
        return business(ReportException.conflict("VERSION_CONFLICT"));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> integrity(DataIntegrityViolationException error) {
        String name = ReportConstraintViolation.recognizedName(error);
        if (name != null) {
            return business(ReportException.conflict(name.startsWith("fk_") ? "TARGET_UNAVAILABLE"
                    : "uk_report_request".equals(name) ? "REQUEST_REUSED" : "ALREADY_OPEN"));
        }
        return failure(error);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> failure(Exception error) {
        log.error("Report operation failed: type={}", error.getClass().getSimpleName());
        ApiResponse<Void> body = ApiResponse.error(500, "Internal server error");
        body.setErrorCode("REPORT_INTERNAL_ERROR");
        return ResponseEntity.internalServerError().body(body);
    }
}
