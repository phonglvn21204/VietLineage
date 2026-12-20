package com.company.project.module.clan.service;

import com.company.project.module.clan.dto.request.InactivitySuccessionRequest;
import com.company.project.module.clan.dto.request.InactivityConsentRequest;
import com.company.project.module.clan.dto.response.InactivitySuccessionResponse;

public interface InactivitySuccessionService {
    InactivitySuccessionResponse get(Long clanId);
    InactivitySuccessionResponse configure(Long clanId, InactivitySuccessionRequest input);
    InactivitySuccessionResponse consent(Long clanId, InactivityConsentRequest input);
    InactivitySuccessionResponse disable(Long clanId, long expectedVersion);
    InactivitySuccessionResponse checkIn(Long clanId);
    void evaluate(Long clanId);
}
