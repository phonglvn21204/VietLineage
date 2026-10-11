package com.company.project.module.storage.support;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.storage.enums.UploadTargetType;

import java.util.Map;

public final class ImageUploadPolicy {
    public static final Map<String, String> MIME_TYPES = Map.of(
            "image/jpeg", ".jpg", "image/png", ".png", "image/webp", ".webp", "image/gif", ".gif");

    private ImageUploadPolicy() {
    }

    public static String extension(String mime) {
        String extension = mime == null ? null : MIME_TYPES.get(mime);
        if (extension == null) {
            throw new BadRequestException("Unsupported image type");
        }
        return extension;
    }

    public static void size(long size) {
        if (size < 1 || size > UploadTargetType.MEDIA_ASSET.getMaxSizeBytes()) {
            throw new BadRequestException("Invalid media file size");
        }
    }
}
