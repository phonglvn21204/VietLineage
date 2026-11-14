package com.company.project.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.catalina.connector.ClientAbortException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

/** A disconnected HTTP response cannot carry an error body. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
@Slf4j
public class DisconnectedClientExceptionHandler {
    @ExceptionHandler({AsyncRequestNotUsableException.class, ClientAbortException.class})
    public void disconnected(Exception exception, HttpServletRequest request) {
        // Handle before domain fallback handlers; do not classify arbitrary IOExceptions as disconnects.
        log.debug("HTTP response no longer writable: method={}, path={}, type={}",
                request.getMethod(), request.getRequestURI(), exception.getClass().getSimpleName());
    }
}
