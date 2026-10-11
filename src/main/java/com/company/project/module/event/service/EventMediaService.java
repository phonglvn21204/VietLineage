package com.company.project.module.event.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.event.dto.request.EventMediaUploadRequest;
import com.company.project.module.event.dto.response.EventMediaChangeResponse;
import com.company.project.module.event.dto.response.EventMediaResponse;
import com.company.project.module.event.dto.response.EventMediaUploadResponse;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;

public interface EventMediaService {
    EventMediaUploadResponse upload(Long callerId, Long clanId, Long eventId, EventMediaUploadRequest request);
    EventMediaChangeResponse finalizeUpload(Long callerId, Long clanId, Long eventId, Long uploadId, long expectedVersion);
    PageResponse<EventMediaResponse> list(Long callerId, Long clanId, Long eventId, int page, int size);
    EventMediaChangeResponse attach(Long callerId, Long clanId, Long eventId, Long assetId, long expectedVersion);
    void detach(Long callerId, Long clanId, Long eventId, Long assetId, long expectedVersion);
    PrivateMediaFileResponse download(Long callerId, Long clanId, Long eventId, Long assetId);
}
