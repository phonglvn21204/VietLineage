package com.company.project.module.clan.dto.response;

import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;

public record SuccessionUploadResponse(Long evidenceId, PrivateMediaFileResponse file) {}
