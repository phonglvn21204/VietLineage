package com.company.project.module.restoration.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.restoration.dto.request.RestorationCreateRequest;
import com.company.project.module.restoration.dto.request.RestorationUploadRequest;
import com.company.project.module.restoration.dto.response.RestorationResponse;
import com.company.project.module.restoration.dto.response.RestorationUploadResponse;
import com.company.project.module.restoration.dto.response.RestorationUsageResponse;
import com.company.project.module.restoration.enums.RestorationQuotaState;
import com.company.project.module.restoration.enums.RestorationStatus;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import java.time.Instant;

public interface RestorationService {
    RestorationResponse saveToAlbum(Long clanId, Long id, long albumId);
    RestorationUploadResponse upload(Long clanId, RestorationUploadRequest request);
    RestorationUploadResponse uploadStatus(Long clanId, Long uploadId);
    RestorationUploadResponse finalizeUpload(Long clanId, Long uploadId, long version);
    RestorationResponse create(Long clanId, RestorationCreateRequest request, String key);
    RestorationResponse retry(Long clanId, Long requestId, String key);
    RestorationResponse detail(Long clanId, Long id);
    RestorationResponse cancel(Long clanId, Long id, long version);
    PageResponse<RestorationResponse> list(Long clanId, RestorationStatus status, int page, int size);
    PrivateMediaFileResponse download(Long clanId, Long id, boolean original);
    RestorationUsageResponse usage(Long clanId, Long periodId);
    PageResponse<RestorationResponse> adminList(Long clanId, Long periodId, RestorationStatus status,
            RestorationQuotaState quotaState, Instant from, Instant to, int page, int size);
    RestorationUsageResponse adminUsage(Long clanId, Long periodId);
}
