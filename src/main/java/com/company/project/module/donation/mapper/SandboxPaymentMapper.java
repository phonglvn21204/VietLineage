package com.company.project.module.donation.mapper;

import com.company.project.module.donation.dto.response.SandboxPaymentResponse;
import com.company.project.module.donation.entity.DonationSandboxPayment;
import org.springframework.stereotype.Component;

@Component
public class SandboxPaymentMapper {
    public SandboxPaymentResponse response(DonationSandboxPayment attempt) {
        return new SandboxPaymentResponse(attempt.getId(), attempt.getStatus(),
                attempt.getSenderAccountNumber(), attempt.getAmount(), attempt.getIssuedAt());
    }
}
