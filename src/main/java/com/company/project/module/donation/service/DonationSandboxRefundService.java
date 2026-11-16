package com.company.project.module.donation.service;

import com.company.project.module.donation.dto.request.SandboxRefundRequest;
import com.company.project.module.donation.dto.response.SandboxRefundResponse;
import com.company.project.module.donation.entity.SePayBankEvent;
import com.company.project.module.donation.model.RefundProcessingResult;

import java.util.List;

public interface DonationSandboxRefundService {
    SandboxRefundResponse initiate(
            Long caller, Long donationId, Long requestId, String key, SandboxRefundRequest body);

    List<SandboxRefundResponse> list(Long caller, Long donationId, Long requestId);

    RefundProcessingResult process(SePayBankEvent event);
}
