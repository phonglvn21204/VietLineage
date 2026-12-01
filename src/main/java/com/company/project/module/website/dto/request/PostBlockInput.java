package com.company.project.module.website.dto.request;

import com.company.project.module.website.enums.PostBlockType;
import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PostBlockInput(PostBlockType type, String text, Long assetId, String caption) {
}
