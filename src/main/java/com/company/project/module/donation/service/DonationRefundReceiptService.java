package com.company.project.module.donation.service;

import com.company.project.module.donation.dto.request.RefundReceiptRequest;
import com.company.project.module.donation.dto.response.RefundReceiptResponse;

public interface DonationRefundReceiptService {
    RefundReceiptResponse detail(Long caller, Long donation, Long transfer);
    RefundReceiptResponse update(Long caller, Long donation, Long transfer, String key, RefundReceiptRequest request);
}
