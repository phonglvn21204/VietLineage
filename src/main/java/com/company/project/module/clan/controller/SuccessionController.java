package com.company.project.module.clan.controller;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.dto.response.SuccessionNoticeResponse;
import com.company.project.module.clan.dto.response.SuccessionPlanResponse;
import com.company.project.module.clan.dto.response.SuccessionRequestResponse;
import com.company.project.module.clan.service.SuccessionService;
import com.company.project.module.clan.validator.SuccessionInput;
import com.company.project.module.familytree.validator.RequestParameterAllowlist;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping("/api/v1/clans/{clanId}/succession")
public class SuccessionController {
    private final SuccessionService service;

    @GetMapping("/designation")
    public ApiResponse<SuccessionPlanResponse> designation(@PathVariable Long clanId,
            @RequestParam(required = false) @Min(1) Long branchId) {
        return ApiResponse.success(service.plan(clanId, branchId));
    }

    @PutMapping("/designation")
    public ApiResponse<SuccessionPlanResponse> configure(@PathVariable Long clanId, @RequestBody JsonNode body) {
        return ApiResponse.success(service.configure(clanId, SuccessionInput.parse(body, "plan")));
    }

    @PostMapping("/designation/accept")
    public ApiResponse<SuccessionPlanResponse> acceptPlan(@PathVariable Long clanId, @RequestBody JsonNode body) {
        return ApiResponse.success(service.acceptPlan(clanId, SuccessionInput.parse(body, "plan-accept")));
    }

    @PostMapping("/requests")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<SuccessionRequestResponse> create(@PathVariable Long clanId, @RequestBody JsonNode body) {
        return ApiResponse.success(service.create(clanId, SuccessionInput.parse(body, "create")));
    }

    @GetMapping("/requests")
    public ApiResponse<PageResponse<SuccessionRequestResponse>> list(@PathVariable Long clanId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam Map<String, String> parameters) {
        allowPage(parameters);
        return ApiResponse.success(service.list(clanId, PageRequest.of(page, size, Sort.by("id").descending())));
    }

    @GetMapping("/requests/{requestId}")
    public ApiResponse<SuccessionRequestResponse> get(@PathVariable Long clanId, @PathVariable Long requestId) {
        return ApiResponse.success(service.get(clanId, requestId));
    }

    @PatchMapping("/requests/{requestId}")
    public ApiResponse<SuccessionRequestResponse> amend(@PathVariable Long clanId, @PathVariable Long requestId,
            @RequestBody JsonNode body) {
        return ApiResponse.success(service.amend(clanId, requestId, SuccessionInput.parse(body, "amend")));
    }

    @PostMapping("/requests/{requestId}/{action}")
    public ApiResponse<SuccessionRequestResponse> act(@PathVariable Long clanId, @PathVariable Long requestId,
            @PathVariable String action, @RequestBody JsonNode body) {
        if (!Set.of("accept", "confirm", "object", "resolve", "cancel", "execute").contains(action)) {
            throw new BadRequestException("Unsupported succession action");
        }
        return ApiResponse.success(service.act(clanId, requestId, action, SuccessionInput.parse(body, action)));
    }

    @PutMapping("/branch-heads/{branchId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void appoint(@PathVariable Long clanId, @PathVariable Long branchId, @RequestBody JsonNode body) {
        service.appointBranchHead(clanId, branchId, SuccessionInput.parse(body, "head"));
    }

    @GetMapping("/notifications")
    public ApiResponse<PageResponse<SuccessionNoticeResponse>> inbox(@PathVariable Long clanId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam Map<String, String> parameters) {
        allowPage(parameters);
        return ApiResponse.success(service.inbox(clanId, PageRequest.of(page, size, Sort.by("id").descending())));
    }

    @PostMapping("/notifications/{noticeId}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@PathVariable Long clanId, @PathVariable Long noticeId) {
        service.readNotice(clanId, noticeId);
    }

    private void allowPage(Map<String, String> parameters) {
        RequestParameterAllowlist.allow(parameters, Set.of("page", "size"), "Unsupported succession parameter");
    }
}
