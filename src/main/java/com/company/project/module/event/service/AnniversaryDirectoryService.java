package com.company.project.module.event.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.event.dto.request.AnniversaryDirectoryRequest;
import com.company.project.module.event.dto.response.AnniversaryDirectoryResponse;

public interface AnniversaryDirectoryService {
    PageResponse<AnniversaryDirectoryResponse> list(Long callerId, Long clanId, AnniversaryDirectoryRequest request);
}
