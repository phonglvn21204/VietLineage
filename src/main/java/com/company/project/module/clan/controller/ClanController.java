package com.company.project.module.clan.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.dto.request.AddClanMemberRequest;
import com.company.project.module.clan.dto.request.AssignRoleRequest;
import com.company.project.module.clan.dto.request.CreateClanRequest;
import com.company.project.module.clan.dto.request.CreateClanRoleRequest;
import com.company.project.module.clan.dto.request.UpdateClanRequest;
import com.company.project.module.clan.dto.response.ClanMemberCandidateResponse;
import com.company.project.module.clan.dto.response.ClanResponse;
import com.company.project.module.clan.dto.response.ClanRoleResponse;
import com.company.project.module.clan.dto.response.MembershipResponse;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.service.ClanService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/clans")
@RequiredArgsConstructor
@Slf4j
public class ClanController {
    private final ClanService clanService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ClanResponse> create(@Valid @RequestBody CreateClanRequest request) {
        return ApiResponse.success(clanService.createClan(request));
    }

    @GetMapping("/{id}")
    public ApiResponse<ClanResponse> getById(@PathVariable Long id) {
        return ApiResponse.success(clanService.getClanById(id));
    }

    @GetMapping
    public ApiResponse<PageResponse<ClanResponse>> getAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("id").descending());
        return ApiResponse.success(clanService.getAllClans(pageable));
    }

    @PutMapping("/{id}")
    public ApiResponse<ClanResponse> update(@PathVariable Long id, @Valid @RequestBody UpdateClanRequest request) {
        return ApiResponse.success(clanService.updateClan(id, request));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        clanService.deleteClan(id);
    }

    @PostMapping("/{id}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<MembershipResponse> addMember(
            @PathVariable Long id, @Valid @RequestBody AddClanMemberRequest request) {
        return ApiResponse.success(clanService.addMember(id, request));
    }

    @GetMapping("/{id}/member-candidates")
    public ApiResponse<ClanMemberCandidateResponse> findMemberCandidate(
            @PathVariable Long id, @RequestParam(required = false) String email) {
        return ApiResponse.success(clanService.findMemberCandidate(id, email));
    }

    @PutMapping("/{id}/members/{userId}/role")
    public ApiResponse<MembershipResponse> assignRole(
            @PathVariable Long id, @PathVariable Long userId, @Valid @RequestBody AssignRoleRequest request) {
        return ApiResponse.success(clanService.assignRole(id, userId, request));
    }

    @GetMapping("/{id}/members")
    public ApiResponse<PageResponse<MembershipResponse>> getMembers(
            @PathVariable Long id,
            @RequestParam(required = false) MembershipStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("id").descending());
        return ApiResponse.success(clanService.getMembers(id, status, pageable));
    }

    @GetMapping("/{id}/roles")
    public ApiResponse<List<ClanRoleResponse>> getRoles(@PathVariable Long id) {
        return ApiResponse.success(clanService.getRoles(id));
    }

    @PostMapping("/{id}/roles")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ClanRoleResponse> createRole(@PathVariable Long id, @Valid @RequestBody CreateClanRoleRequest request) {
        request.setClanId(id);
        return ApiResponse.success(clanService.createRole(request));
    }
}

