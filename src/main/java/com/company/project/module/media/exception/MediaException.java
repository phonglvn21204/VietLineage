package com.company.project.module.media.exception;

import com.company.project.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class MediaException extends BusinessException {

    public MediaException(String errorCode, String message, HttpStatus httpStatus) {
        super(errorCode, message, httpStatus);
    }

    public static MediaException invalidRequest(String message) {
        return new MediaException("INVALID_MEDIA_REQUEST", message, HttpStatus.BAD_REQUEST);
    }

    public static MediaException albumNotEmpty() {
        return new MediaException("ALBUM_NOT_EMPTY", "Album contains assets and cannot be deleted without cascade option", HttpStatus.CONFLICT);
    }

    public static MediaException duplicateAlbumName(String name) {
        return new MediaException("DUPLICATE_ALBUM_NAME", "Album name already exists in this clan: " + name, HttpStatus.CONFLICT);
    }
}
