package com.company.project.module.restoration.dto.response;
import com.company.project.module.restoration.enums.RestorationMode;
import com.company.project.module.restoration.enums.RestorationQuotaState;
import com.company.project.module.restoration.enums.RestorationStatus;
import java.time.Instant;
public record RestorationResponse(Long requestId, Long clanId, Long periodId, long version,
        RestorationStatus status, RestorationQuotaState quotaState, RestorationMode mode,
        Instant queuedAt, Instant completedAt, String errorCode, boolean hasResult, boolean aiAssisted,
        Long savedAlbumId, Long savedMediaAssetId) {
}
