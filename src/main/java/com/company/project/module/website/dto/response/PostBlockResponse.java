package com.company.project.module.website.dto.response;

import com.company.project.module.website.enums.PostBlockType;
import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PostBlockResponse(
        PostBlockType type,
        String text,
        Long assetId,
        String caption,
        String mimeType,
        Long fileSize,
        String fileName) {
}
