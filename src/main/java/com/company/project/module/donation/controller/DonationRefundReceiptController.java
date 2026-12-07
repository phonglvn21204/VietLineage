package com.company.project.module.donation.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.donation.dto.request.RefundReceiptRequest;
import com.company.project.module.donation.dto.response.RefundReceiptResponse;
import com.company.project.module.donation.service.DonationRefundReceiptService;
import com.company.project.module.donation.support.DonationHttpInput;
import com.company.project.module.donation.support.DonationJsonInput;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/donations/{id}/refund-transfers/{transferId}/receipt")
@RequiredArgsConstructor
public class DonationRefundReceiptController {
    private final DonationRefundReceiptService service;
    private final DonationHttpInput http;
    private final DonationJsonInput json;

    @GetMapping
    public ApiResponse<RefundReceiptResponse> detail(@AuthenticationPrincipal Long userId,
            @PathVariable Long id, @PathVariable Long transferId,
            @RequestParam MultiValueMap<String, String> query) {
        http.noQuery(query);
        return ApiResponse.success(service.detail(userId, id, transferId));
    }

    @PostMapping
    public ApiResponse<RefundReceiptResponse> update(@AuthenticationPrincipal Long userId,
            @PathVariable Long id, @PathVariable Long transferId, @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        return ApiResponse.success(service.update(userId, id, transferId, http.key(headers),
                RefundReceiptRequest.fromJson(json.read(raw, Set.of("expectedVersion", "state", "reason", "proofId")))));
    }
}
