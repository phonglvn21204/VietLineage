package com.company.project.module.media.exception;

import com.company.project.common.exception.ResourceNotFoundException;

public class MediaAlbumNotFoundException extends ResourceNotFoundException {

    public MediaAlbumNotFoundException(Long albumId) {
        super("MediaAlbum", albumId);
    }
}
