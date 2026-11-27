package com.company.project.module.profileshare.controller;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.response.ApiResponse;
import org.springframework.core.annotation.Order;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Public capability URLs and private payloads must not reach the global request-URI logger. */
@Order(-10)
@RestControllerAdvice(assignableTypes = ProfileShareController.class)
public class ProfileShareExceptionHandler {
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> business(BusinessException ex) {
        var body = ApiResponse.<Void>error(ex.getHttpStatus().value(), ex.getMessage());
        body.setErrorCode(ex.getErrorCode());
        return ResponseEntity.status(ex.getHttpStatus()).body(body);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiResponse<Void>> invalid(Exception ex) {
        return ResponseEntity.badRequest().body(ApiResponse.error(400, "Invalid profile sharing request"));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> media(Exception ex) {
        return ResponseEntity.status(415).body(ApiResponse.error(415, "JSON required"));
    }

    @ExceptionHandler({OptimisticLockingFailureException.class, PessimisticLockingFailureException.class})
    public ResponseEntity<ApiResponse<Void>> conflict(Exception ex) {
        return ResponseEntity.status(409).body(ApiResponse.error(409, "Reload sharing settings and try again"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> failure(Exception ex) {
        return ResponseEntity.internalServerError().body(ApiResponse.error(500, "Profile sharing unavailable"));
    }
}
