package com.company.project.common.response;

import lombok.*;

import java.time.LocalDateTime;

/**
 * Error payload for non-validation / diagnostic responses.
 * Controllers return {@link ApiResponse}; this type is for logging/docs parity.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ErrorResponse {

    private String errorCode;
    private String message;
    private LocalDateTime timestamp;
    private String path;
}

