package com.company.project.module.moderation.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.moderation.dto.request.ConcludeReportRequest;
import com.company.project.module.moderation.dto.request.CreateReportRequest;
import com.company.project.module.moderation.dto.request.StartReportReviewRequest;
import com.company.project.module.moderation.dto.response.ReportDetailResponse;
import com.company.project.module.moderation.dto.response.ReportHistoryResponse;
import com.company.project.module.moderation.dto.response.ReportQueueResponse;
import com.company.project.module.moderation.dto.response.ReportReceiptResponse;
import com.company.project.module.moderation.dto.response.ReportSubmissionResponse;
import com.company.project.module.moderation.enums.ReportStatus;

import java.util.List;

public interface ReportService {
    ReportSubmissionResponse submit(Long userId, Long clanId, CreateReportRequest request);

    PageResponse<ReportReceiptResponse> ownList(Long userId, int page, int size, ReportStatus status);

    ReportDetailResponse ownDetail(Long userId, Long reportId);

    PageResponse<ReportQueueResponse> queue(Long userId, Long clanId, int page, int size, ReportStatus status);

    ReportDetailResponse detail(Long userId, Long clanId, Long reportId);

    List<ReportHistoryResponse> history(Long userId, Long clanId, Long reportId);

    ReportReceiptResponse start(Long userId, Long clanId, Long reportId, StartReportReviewRequest request);

    ReportReceiptResponse conclude(Long userId, Long clanId, Long reportId, ConcludeReportRequest request);
}
