package com.company.project.module.clan.service;

import com.company.project.module.clan.dto.request.SuccessionUploadCommand;
import com.company.project.module.clan.dto.response.SuccessionRequestResponse;
import com.company.project.module.clan.dto.response.SuccessionUploadResponse;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;

public interface SuccessionEvidenceService {
    SuccessionUploadResponse upload(Long clanId, Long requestId, SuccessionUploadCommand command);
    SuccessionRequestResponse finalizeUpload(Long clanId, Long requestId, Long evidenceId, long expectedVersion);
    PrivateMediaFileResponse download(Long clanId, Long requestId, Long evidenceId);
}
