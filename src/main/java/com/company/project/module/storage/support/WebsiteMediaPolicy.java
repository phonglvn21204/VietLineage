package com.company.project.module.storage.support;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.media.enums.MediaType;

import java.util.Map;

/** Allowed formats, size limits, and file-header signatures for clan website media uploads. */
public final class WebsiteMediaPolicy {
    public static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;
    public static final long MAX_PDF_BYTES = 20L * 1024 * 1024;
    public static final long MAX_VIDEO_BYTES = 100L * 1024 * 1024;
    public static final int SIGNATURE_READ_BYTES = 64;

    private static final Map<String, Spec> SPECS = Map.of(
            "image/jpeg", new Spec(".jpg", MediaType.IMAGE, MAX_IMAGE_BYTES),
            "image/png", new Spec(".png", MediaType.IMAGE, MAX_IMAGE_BYTES),
            "image/webp", new Spec(".webp", MediaType.IMAGE, MAX_IMAGE_BYTES),
            "video/mp4", new Spec(".mp4", MediaType.VIDEO, MAX_VIDEO_BYTES),
            "video/webm", new Spec(".webm", MediaType.VIDEO, MAX_VIDEO_BYTES),
            "application/pdf", new Spec(".pdf", MediaType.DOCUMENT, MAX_PDF_BYTES));

    private record Spec(String extension, MediaType mediaType, long maxBytes) {
    }

    private WebsiteMediaPolicy() {
    }

    public static String extension(String mime) {
        return spec(mime).extension();
    }

    public static MediaType mediaType(String mime) {
        return spec(mime).mediaType();
    }

    public static long maxSizeBytes(String mime) {
        return spec(mime).maxBytes();
    }

    public static void validate(String mime, long size) {
        Spec spec = spec(mime);
        if (size < 1 || size > spec.maxBytes()) {
            throw new BadRequestException("Invalid website media file size");
        }
    }

    public static boolean signature(byte[] bytes, String mime) {
        if (bytes == null || mime == null) {
            return false;
        }
        return switch (mime) {
            case "image/jpeg" -> bytes.length >= 3
                    && bytes[0] == (byte) 0xFF
                    && bytes[1] == (byte) 0xD8
                    && bytes[2] == (byte) 0xFF;
            case "image/png" -> bytes.length >= 8
                    && bytes[0] == (byte) 0x89
                    && bytes[1] == 0x50
                    && bytes[2] == 0x4E
                    && bytes[3] == 0x47
                    && bytes[4] == 0x0D
                    && bytes[5] == 0x0A
                    && bytes[6] == 0x1A
                    && bytes[7] == 0x0A;
            case "image/webp" -> bytes.length >= 12
                    && bytes[0] == 'R'
                    && bytes[1] == 'I'
                    && bytes[2] == 'F'
                    && bytes[3] == 'F'
                    && bytes[8] == 'W'
                    && bytes[9] == 'E'
                    && bytes[10] == 'B'
                    && bytes[11] == 'P';
            case "application/pdf" -> bytes.length >= 5
                    && bytes[0] == '%'
                    && bytes[1] == 'P'
                    && bytes[2] == 'D'
                    && bytes[3] == 'F'
                    && bytes[4] == '-';
            case "video/mp4" -> bytes.length >= 8
                    && bytes[4] == 'f'
                    && bytes[5] == 't'
                    && bytes[6] == 'y'
                    && bytes[7] == 'p';
            case "video/webm" -> bytes.length >= 4
                    && bytes[0] == 0x1A
                    && bytes[1] == 0x45
                    && bytes[2] == (byte) 0xDF
                    && bytes[3] == (byte) 0xA3;
            default -> false;
        };
    }

    private static Spec spec(String mime) {
        Spec spec = mime == null ? null : SPECS.get(mime);
        if (spec == null) {
            throw new BadRequestException("Unsupported website media type");
        }
        return spec;
    }
}
