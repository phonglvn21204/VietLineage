package com.company.project.module.event.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.event.dto.request.AnniversaryDirectoryRequest;
import com.company.project.module.event.dto.response.AnniversaryDirectoryResponse;
import com.company.project.module.event.service.AnniversaryDirectoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/clans/{clanId}/anniversaries")
public class AnniversaryDirectoryController {
    private final AnniversaryDirectoryService service;

    @GetMapping
    public ApiResponse<PageResponse<AnniversaryDirectoryResponse>> list(
            @AuthenticationPrincipal Long callerId, @PathVariable Long clanId,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.list(callerId, clanId, AnniversaryDirectoryRequest.fromQuery(query)));
    }
}
