package com.company.project.module.clan.dto.request;

public record SuccessionUploadCommand(long expectedVersion, String contentType, long sizeBytes) {}
