package com.company.project.module.eventfinance.service;

import com.company.project.module.eventfinance.dto.request.EventFinanceRequests;
import com.company.project.module.eventfinance.dto.response.EventFinanceResponses;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;

public interface EventFinanceProofService {
    EventFinanceResponses.Upload reserve(
            Long caller, Long clan, Long event, EventFinanceRequests.Proof request);

    EventFinanceResponses.Proof finish(
            Long caller, Long clan, Long event, Long ticket, long expectedTargetVersion);

    PrivateMediaFileResponse download(Long caller, Long clan, Long event, Long proof);
}
