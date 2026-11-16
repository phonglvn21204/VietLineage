package com.company.project.module.donation.service;

import com.company.project.module.donation.dto.request.SandboxPaymentRequest;
import com.company.project.module.donation.dto.response.SandboxPaymentResponse;
import com.company.project.module.donation.dto.response.SandboxPaymentStateResponse;

public interface DonationSandboxPaymentService {
    SandboxPaymentStateResponse state(Long caller, Long donationId);
    SandboxPaymentResponse initiate(Long caller, Long donationId, String key, SandboxPaymentRequest body);
}
