package com.company.project.module.media.exception;

import com.company.project.common.exception.ResourceNotFoundException;

public class MediaAssetNotFoundException extends ResourceNotFoundException {

    public MediaAssetNotFoundException(Long assetId) {
        super("MediaAsset", assetId);
    }
}
