package com.company.project.module.geocoding.service;

import com.company.project.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoongRateLimiterTest {

    @Test
    void perUserAndGlobalRateCapsFailClosed() {
        GoongRateLimiter limiter = new GoongRateLimiter(2, 3);
        limiter.acquire(1L);
        limiter.acquire(1L);
        assertThatThrownBy(() -> limiter.acquire(1L))
                .isInstanceOf(BusinessException.class)
                .extracting("httpStatus").isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        limiter.acquire(2L);
        assertThatThrownBy(() -> limiter.acquire(3L))
                .isInstanceOf(BusinessException.class)
                .extracting("httpStatus").isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }
}

