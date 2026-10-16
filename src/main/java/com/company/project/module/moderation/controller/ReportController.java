package com.company.project.module.moderation.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.moderation.dto.request.ConcludeReportRequest;
import com.company.project.module.moderation.dto.request.CreateReportRequest;
import com.company.project.module.moderation.dto.request.StartReportReviewRequest;
import com.company.project.module.moderation.dto.response.ReportDetailResponse;
import com.company.project.module.moderation.dto.response.ReportHistoryResponse;
import com.company.project.module.moderation.dto.response.ReportQueueResponse;
import com.company.project.module.moderation.dto.response.ReportReceiptResponse;
import com.company.project.module.moderation.dto.response.ReportSubmissionResponse;
import com.company.project.module.moderation.service.ReportService;
import com.company.project.module.moderation.support.ReportInput;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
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

import java.util.List;
import java.util.Set;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class ReportController {
    private final ReportService service;

    @PostMapping("/clans/{clanId}/reports")
    public ResponseEntity<ApiResponse<ReportReceiptResponse>> submit(@AuthenticationPrincipal Long userId,
            @PathVariable Long clanId, @RequestParam MultiValueMap<String, String> query,
            @RequestHeader(value = "Content-Type", required = false) String type, @RequestBody String body) {
        ReportInput.query(query, Set.of(), null);
        ReportInput.json(type);
        ReportSubmissionResponse result = service.submit(userId, clanId, CreateReportRequest.parse(body));
        return result.created() ? ResponseEntity.status(201).body(ApiResponse.created(result.receipt()))
                : ResponseEntity.ok(ApiResponse.success(result.receipt()));
    }

    @GetMapping("/reports/me")
    public ApiResponse<PageResponse<ReportReceiptResponse>> ownList(@AuthenticationPrincipal Long userId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body) {
        ReportInput.query(query, Set.of("page", "size", "status"), body);
        return ApiResponse.success(service.ownList(userId, ReportInput.page(query, "page", 0),
                ReportInput.page(query, "size", 20), ReportInput.status(query)));
    }

    @GetMapping("/reports/me/{reportId}")
    public ApiResponse<ReportDetailResponse> ownDetail(@AuthenticationPrincipal Long userId, @PathVariable Long reportId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body) {
        ReportInput.query(query, Set.of(), body);
        return ApiResponse.success(service.ownDetail(userId, reportId));
    }

    @GetMapping("/clans/{clanId}/reports")
    public ApiResponse<PageResponse<ReportQueueResponse>> queue(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) String body) {
        ReportInput.query(query, Set.of("page", "size", "status"), body);
        return ApiResponse.success(service.queue(userId, clanId, ReportInput.page(query, "page", 0),
                ReportInput.page(query, "size", 20), ReportInput.status(query)));
    }

    @GetMapping("/clans/{clanId}/reports/{reportId}")
    public ApiResponse<ReportDetailResponse> detail(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @PathVariable Long reportId, @RequestParam MultiValueMap<String, String> query,
            @RequestBody(required = false) String body) {
        ReportInput.query(query, Set.of(), body);
        return ApiResponse.success(service.detail(userId, clanId, reportId));
    }

    @GetMapping("/clans/{clanId}/reports/{reportId}/history")
    public ApiResponse<List<ReportHistoryResponse>> history(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @PathVariable Long reportId, @RequestParam MultiValueMap<String, String> query,
            @RequestBody(required = false) String body) {
        ReportInput.query(query, Set.of(), body);
        return ApiResponse.success(service.history(userId, clanId, reportId));
    }

    @PostMapping("/clans/{clanId}/reports/{reportId}/start-review")
    public ApiResponse<ReportReceiptResponse> start(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @PathVariable Long reportId, @RequestParam MultiValueMap<String, String> query,
            @RequestHeader(value = "Content-Type", required = false) String type, @RequestBody String body) {
        ReportInput.query(query, Set.of(), null);
        ReportInput.json(type);
        return ApiResponse.success(service.start(userId, clanId, reportId, StartReportReviewRequest.parse(body)));
    }

    @PostMapping("/clans/{clanId}/reports/{reportId}/conclusion")
    public ApiResponse<ReportReceiptResponse> conclude(@AuthenticationPrincipal Long userId, @PathVariable Long clanId,
            @PathVariable Long reportId, @RequestParam MultiValueMap<String, String> query,
            @RequestHeader(value = "Content-Type", required = false) String type, @RequestBody String body) {
        ReportInput.query(query, Set.of(), null);
        ReportInput.json(type);
        return ApiResponse.success(service.conclude(userId, clanId, reportId, ConcludeReportRequest.parse(body)));
    }
}
