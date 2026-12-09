package com.company.project.module.storage.support;

import com.company.project.common.exception.BadRequestException;

public final class SuccessionProofPolicy {
    private SuccessionProofPolicy() {}

    public static String extension(String mime) {
        if (mime == null) {
            throw new BadRequestException("Evidence content type is required");
        }
        return switch (mime) {
            case "image/jpeg" -> "jpg";
            case "image/png" -> "png";
            case "application/pdf" -> "pdf";
            default -> throw new BadRequestException("Evidence must be JPEG, PNG or PDF");
        };
    }

    public static void size(long size) {
        if (size < 1 || size > 10485760) {
            throw new BadRequestException("Evidence must be between 1 byte and 10 MiB");
        }
    }
}
