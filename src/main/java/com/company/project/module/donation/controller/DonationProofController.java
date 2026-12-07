package com.company.project.module.donation.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.donation.dto.request.DonationProofRequest;
import com.company.project.module.donation.dto.response.DonationProofResponse;
import com.company.project.module.donation.dto.response.DonationProofTicketResponse;
import com.company.project.module.donation.service.DonationProofService;
import com.company.project.module.donation.support.DonationHttpInput;
import com.company.project.module.donation.support.DonationJsonInput;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/donations/{id}")
@RequiredArgsConstructor
public class DonationProofController {
    private final DonationProofService service;
    private final DonationJsonInput json;
    private final DonationHttpInput http;

    @PostMapping("/refund-transfers/{transferId}/receipt/proof-uploads")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DonationProofTicketResponse> disputeUpload(@AuthenticationPrincipal Long userId,
            @PathVariable Long id, @PathVariable Long transferId, @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        return ApiResponse.created(service.reserve(userId, id,
                DonationProofRequest.dispute(json.read(raw, Set.of("expectedVersion", "mime", "sizeBytes")), transferId)));
    }

    @PostMapping("/refund-transfers/{transferId}/receipt/proof-uploads/{ticket}/finalize")
    public ApiResponse<DonationProofResponse> disputeFinalize(@AuthenticationPrincipal Long userId,
            @PathVariable Long id, @PathVariable Long transferId, @PathVariable Long ticket,
            @RequestHeader HttpHeaders headers, @RequestParam MultiValueMap<String, String> query,
            @RequestBody String raw) {
        http.mutation(headers, query);
        return ApiResponse.success(service.finalizeDispute(userId, id, transferId, ticket,
                DonationJsonInput.version(json.read(raw, Set.of("expectedVersion")), "expectedVersion")));
    }

    @GetMapping("/refund-transfers/{transferId}/receipt/proofs/{proof}/download")
    public ApiResponse<DonationProofTicketResponse> disputeDownload(@AuthenticationPrincipal Long userId,
            @PathVariable Long id, @PathVariable Long transferId, @PathVariable Long proof,
            @RequestParam MultiValueMap<String, String> query) {
        http.noQuery(query);
        return ApiResponse.success(service.downloadDispute(userId, id, transferId, proof));
    }

    @PostMapping("/receipt-uploads")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DonationProofTicketResponse> receiptUpload(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @RequestHeader HttpHeaders headers, @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        var body = json.read(raw, Set.of("expectedVersion", "mime", "sizeBytes"));
        return ApiResponse.created(service.reserve(userId, id, DonationProofRequest.read(body, false)));
    }

    @PostMapping("/receipt-uploads/{ticket}/finalize")
    public ApiResponse<DonationProofResponse> receiptFinalize(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @PathVariable Long ticket, @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        return ApiResponse.success(service.finalizeUpload(userId, id, ticket,
                DonationJsonInput.version(json.read(raw, Set.of("expectedVersion")), "expectedVersion"), false));
    }

    @GetMapping("/receipts/{proof}/download")
    public ApiResponse<DonationProofTicketResponse> receiptDownload(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @PathVariable Long proof, @RequestParam MultiValueMap<String, String> query) {
        http.noQuery(query);
        return ApiResponse.success(service.download(userId, id, proof, false));
    }

    @PostMapping("/proof-uploads")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DonationProofTicketResponse> proofUpload(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @RequestHeader HttpHeaders headers, @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        var body = json.read(raw, Set.of("expectedVersion", "purpose", "refundRequestId", "mime", "sizeBytes"));
        return ApiResponse.created(service.reserve(userId, id, DonationProofRequest.read(body, true)));
    }

    @PostMapping("/proof-uploads/{ticket}/finalize")
    public ApiResponse<DonationProofResponse> proofFinalize(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @PathVariable Long ticket, @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        return ApiResponse.success(service.finalizeUpload(userId, id, ticket,
                DonationJsonInput.version(json.read(raw, Set.of("expectedVersion")), "expectedVersion"), true));
    }

    @GetMapping("/proofs/{proof}/download")
    public ApiResponse<DonationProofTicketResponse> proofDownload(@AuthenticationPrincipal Long userId, @PathVariable Long id,
            @PathVariable Long proof, @RequestParam MultiValueMap<String, String> query) {
        http.noQuery(query);
        return ApiResponse.success(service.download(userId, id, proof, true));
    }
}
