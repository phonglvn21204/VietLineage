package com.company.project.service;

import com.company.project.dto.request.AddClanMemberRequest;
import com.company.project.dto.request.AssignRoleRequest;
import com.company.project.dto.request.CreateClanRequest;
import com.company.project.dto.request.CreateClanRoleRequest;
import com.company.project.dto.request.UpdateClanRequest;
import com.company.project.dto.response.ClanResponse;
import com.company.project.dto.response.ClanRoleResponse;
import com.company.project.dto.response.ClanMemberCandidateResponse;
import com.company.project.dto.response.MembershipResponse;
import com.company.project.dto.response.PageResponse;
import com.company.project.entity.enums.MembershipStatus;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface ClanService {
    ClanResponse createClan(CreateClanRequest request);
    ClanResponse getClanById(Long id);
    PageResponse<ClanResponse> getAllClans(Pageable pageable);
    ClanResponse updateClan(Long id, UpdateClanRequest request);
    void deleteClan(Long id);
    MembershipResponse addMember(Long clanId, AddClanMemberRequest request);
    ClanMemberCandidateResponse findMemberCandidate(Long clanId, String email);
    MembershipResponse assignRole(Long clanId, Long userId, AssignRoleRequest request);
    PageResponse<MembershipResponse> getMembers(Long clanId, MembershipStatus status, Pageable pageable);
    List<ClanRoleResponse> getRoles(Long clanId);
    ClanRoleResponse createRole(CreateClanRoleRequest request);
}
