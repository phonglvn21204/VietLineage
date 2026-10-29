package com.company.project.module.media.exception;

import com.company.project.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class MediaAssetInUseException extends BusinessException {

    public MediaAssetInUseException(Long assetId) {
        super("MEDIA_ASSET_IN_USE", "Media asset " + assetId + " is currently in use by an event, family member, or restoration request and cannot be deleted", HttpStatus.CONFLICT);
    }
}
