package com.company.project.module.event.service;

import com.company.project.module.event.dto.request.GenerateAnniversaryRequest;
import com.company.project.module.event.dto.response.AnniversaryPreviewResponse;
import com.company.project.module.event.dto.response.EventResponse;

import java.util.List;

public interface AnniversaryService {
    AnniversaryPreviewResponse preview(Long callerId, Long clanId, Long memberId, int year);

    List<EventResponse> generate(Long callerId, Long clanId, Long memberId, GenerateAnniversaryRequest request);
}
