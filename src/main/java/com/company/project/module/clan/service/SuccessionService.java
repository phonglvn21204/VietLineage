package com.company.project.module.clan.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.dto.request.SuccessionCommand;
import com.company.project.module.clan.dto.response.SuccessionNoticeResponse;
import com.company.project.module.clan.dto.response.SuccessionPlanResponse;
import com.company.project.module.clan.dto.response.SuccessionRequestResponse;
import org.springframework.data.domain.Pageable;

public interface SuccessionService {
    SuccessionPlanResponse plan(Long clanId, Long branchId);
    SuccessionPlanResponse configure(Long clanId, SuccessionCommand request);
    SuccessionPlanResponse acceptPlan(Long clanId, SuccessionCommand request);
    SuccessionRequestResponse create(Long clanId, SuccessionCommand request);
    SuccessionRequestResponse get(Long clanId, Long requestId);
    PageResponse<SuccessionRequestResponse> list(Long clanId, Pageable pageable);
    SuccessionRequestResponse amend(Long clanId, Long requestId, SuccessionCommand request);
    SuccessionRequestResponse act(Long clanId, Long requestId, String action, SuccessionCommand request);
    void appointBranchHead(Long clanId, Long branchId, SuccessionCommand request);
    PageResponse<SuccessionNoticeResponse> inbox(Long clanId, Pageable pageable);
    void readNotice(Long clanId, Long noticeId);
}
