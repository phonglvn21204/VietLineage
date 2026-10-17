package com.company.project.module.website.dto.response;

public record AccessCodeCreatedResponse(AccessCodeResponse metadata, String code) {
    @Override
    public String toString() {
        return "AccessCodeCreatedResponse[REDACTED]";
    }
}
