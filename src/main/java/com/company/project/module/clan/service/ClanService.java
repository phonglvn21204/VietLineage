package com.company.project.module.clan.service;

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
import java.util.List;
import org.springframework.data.domain.Pageable;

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

