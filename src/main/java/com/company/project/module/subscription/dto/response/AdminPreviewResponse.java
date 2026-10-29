package com.company.project.module.subscription.dto.response;

public record AdminPreviewResponse(long version, long affectedClans, boolean acknowledgementRequired,
        String applicability) {
}
