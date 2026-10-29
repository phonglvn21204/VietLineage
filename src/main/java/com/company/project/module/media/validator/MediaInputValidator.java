package com.company.project.module.media.validator;

import com.company.project.module.media.dto.request.CreateMediaAssetRequest;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.exception.MediaException;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;

@Component
public class MediaInputValidator {

    public static final long MAX_FILE_SIZE = 20L * 1024 * 1024; // 20 MB

    private static final Set<String> ALLOWED_IMAGE_MIMES = Set.of(
            "image/jpeg", "image/png", "image/webp", "image/gif"
    );

    private static final Set<String> ALLOWED_VIDEO_MIMES = Set.of(
            "video/mp4", "video/quicktime", "video/webm"
    );

    private static final Set<String> ALLOWED_AUDIO_MIMES = Set.of(
            "audio/mpeg", "audio/wav", "audio/mp3", "audio/ogg"
    );

    private static final Set<String> ALLOWED_DOCUMENT_MIMES = Set.of(
            "application/pdf"
    );

    public void validateAssetUpload(CreateMediaAssetRequest request) {
        if (request.getFileSize() == null || request.getFileSize() <= 0) {
            throw MediaException.invalidRequest("File size must be positive");
        }
        if (request.getFileSize() > MAX_FILE_SIZE) {
            throw MediaException.invalidRequest("File size exceeds maximum allowed limit of 20MB");
        }

        if (request.getFileUrl() == null || !isValidUrl(request.getFileUrl())) {
            throw MediaException.invalidRequest("File URL must be a valid HTTP or HTTPS URL");
        }

        if (request.getThumbnailUrl() != null && !request.getThumbnailUrl().isBlank()
                && !isValidUrl(request.getThumbnailUrl())) {
            throw MediaException.invalidRequest("Thumbnail URL must be a valid HTTP or HTTPS URL");
        }

        validateMimeType(request.getMediaType(), request.getMimeType());
    }

    public void validateMimeType(MediaType mediaType, String mimeType) {
        if (mimeType == null || mimeType.isBlank()) {
            throw MediaException.invalidRequest("MIME type cannot be blank");
        }

        String normalized = mimeType.trim().toLowerCase(Locale.ROOT);
        boolean valid = switch (mediaType) {
            case IMAGE -> ALLOWED_IMAGE_MIMES.contains(normalized);
            case VIDEO -> ALLOWED_VIDEO_MIMES.contains(normalized);
            case AUDIO -> ALLOWED_AUDIO_MIMES.contains(normalized);
            case DOCUMENT -> ALLOWED_DOCUMENT_MIMES.contains(normalized);
            case OTHER -> true;
        };

        if (!valid) {
            throw MediaException.invalidRequest(
                    "Unsupported MIME type '" + normalized + "' for media type " + mediaType);
        }
    }

    public static boolean isValidUrl(String url) {
        if (url == null) {
            return false;
        }
        String lower = url.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://");
    }
}
