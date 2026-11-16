package com.company.project.module.eventfinance.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.eventfinance.dto.response.EventFinanceResponses;
import com.company.project.module.eventfinance.exception.EventFinanceException;
import com.company.project.module.eventfinance.service.EventFinanceReportService;
import com.company.project.module.eventfinance.support.EventFinanceAccess;
import com.company.project.module.eventfinance.support.EventFinanceReportReader;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class EventFinanceReportServiceImpl implements EventFinanceReportService {
    private final EventFinanceAccess access;
    private final EventFinanceReportReader reader;
    private final ObjectMapper json;

    @Override
    public EventFinanceResponses.Report report(Long caller, Long clan, Long event) {
        var p = access.plan(access.caller(caller), clan, event, false);
        if (p.getState().equals("SETTLED")) {
            try {
                return json.readValue(p.getSettlementJson(), EventFinanceResponses.Report.class);
            } catch (JsonProcessingException failure) {
                throw EventFinanceException.conflict();
            }
        }
        return reader.current(p);
    }

    @Override
    public PageResponse<EventFinanceResponses.Contribution> contributions(
            Long caller, Long clan, Long event, Pageable page) {
        var p = access.plan(access.caller(caller), clan, event, true);
        return reader.contributions(p, page);
    }
}
