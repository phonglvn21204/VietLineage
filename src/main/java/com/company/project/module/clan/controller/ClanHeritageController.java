package com.company.project.module.clan.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.clan.dto.response.ClanHeritageResponse;
import com.company.project.module.clan.service.ClanHeritageService;
import com.company.project.module.clan.validator.ClanHeritageInput;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/clans/{clanId}/heritage-profile")
@RequiredArgsConstructor
public class ClanHeritageController {
    private final ClanHeritageService service;
    private final ObjectMapper json;

    @GetMapping
    public ApiResponse<ClanHeritageResponse> get(@PathVariable Long clanId) {
        return ApiResponse.success(service.get(clanId));
    }

    @PatchMapping
    public ApiResponse<ClanHeritageResponse> patch(@PathVariable Long clanId, @RequestBody JsonNode body) {
        return ApiResponse.success(service.patch(clanId, ClanHeritageInput.patch(body, json)));
    }
}
