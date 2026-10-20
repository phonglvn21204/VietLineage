package com.company.project.module.event.dto.response;

import com.company.project.module.media.enums.MediaType;

import java.time.LocalDateTime;

public record EventMediaResponse(Long id, MediaType mediaType, String mimeType, Long fileSize, LocalDateTime createdAt) {
}
