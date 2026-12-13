package com.company.project.module.restoration.mapper;

import com.company.project.module.restoration.dto.response.RestorationResponse;
import com.company.project.module.restoration.dto.response.RestorationUploadResponse;
import com.company.project.module.restoration.entity.RestorationRequest;
import com.company.project.module.restoration.entity.RestorationUpload;
import com.company.project.module.restoration.enums.RestorationStatus;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;

public final class RestorationMapper {
    private RestorationMapper() {
    }
    public static RestorationResponse response(RestorationRequest r) {
        var saved = r.getRestoredMedia();
        var album = saved == null ? null : saved.getAlbum();
        return new RestorationResponse(r.getId(), r.getClanId(), r.getSubscriptionPeriodId(), r.getVersion(),
                r.getStatus(), r.getQuotaState(), r.getMode(), r.getQueuedAt(), r.getCompletedAt(),
                r.getFailureCode(), r.getStatus() == RestorationStatus.DONE, true,
                album == null ? null : album.getId(), album == null ? null : saved.getId());
    }
    public static RestorationUploadResponse upload(RestorationUpload r, PrivateMediaFileResponse file) {
        return new RestorationUploadResponse(r.getId(), r.getVersion(), r.getStatus(), r.getExpiresAt(), file);
    }
}
