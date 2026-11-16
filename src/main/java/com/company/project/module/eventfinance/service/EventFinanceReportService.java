package com.company.project.module.eventfinance.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.eventfinance.dto.response.EventFinanceResponses;

import org.springframework.data.domain.Pageable;

public interface EventFinanceReportService {
    EventFinanceResponses.Report report(Long caller, Long clan, Long event);

    PageResponse<EventFinanceResponses.Contribution> contributions(
            Long caller, Long clan, Long event, Pageable page);
}
