package com.company.project.service.impl;

import com.company.project.dto.request.AddClanMemberRequest;
import com.company.project.dto.request.AssignRoleRequest;
import com.company.project.dto.request.CreateClanRoleRequest;
import com.company.project.dto.request.CreateClanRequest;
import com.company.project.dto.request.UpdateClanRequest;
import com.company.project.dto.response.ClanResponse;
import com.company.project.dto.response.ClanRoleResponse;
import com.company.project.dto.response.ClanMemberCandidateResponse;
import com.company.project.dto.response.MembershipResponse;
import com.company.project.dto.response.PageResponse;
import com.company.project.entity.Clan;
import com.company.project.entity.ClanMembership;
import com.company.project.entity.ClanRole;
import com.company.project.entity.enums.MembershipStatus;
import com.company.project.entity.enums.ClanRoleType;
import com.company.project.service.ClanAuthorization;
import com.company.project.entity.User;
import com.company.project.exception.DuplicateResourceException;
import com.company.project.exception.BusinessException;
import org.springframework.http.HttpStatus;
import com.company.project.exception.ResourceNotFoundException;
import com.company.project.exception.ValidationException;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import com.company.project.mapper.ClanMapper;
import com.company.project.repository.ClanMembershipRepository;
import com.company.project.repository.ClanRepository;
import com.company.project.repository.ClanRoleRepository;
import com.company.project.repository.UserRepository;
import com.company.project.service.ClanService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
class ClanServiceImpl implements ClanService {
    private static final String MEMBERSHIP_UNIQUE_CONSTRAINT = "uk_clan_memberships_user_clan";
    private static final String UNIQUE_VIOLATION_SQL_STATE = "23505";

    private final ClanRepository clanRepository;
    private final ClanMembershipRepository membershipRepository;
    private final ClanRoleRepository roleRepository;
    private final UserRepository userRepository;
    private final ClanMapper clanMapper;
    private final ClanAuthorization clanAuthorization;
    private final Validator validator;

    private record CandidateEmail(@NotBlank @Email @Size(max = 255) String value) {}

    @Override
    @Transactional
    public ClanResponse createClan(CreateClanRequest request) {
        log.info("Creating clan name={}", request.getName());
        if (request.getCode() != null && clanRepository.existsByCode(request.getCode())) {
            throw new DuplicateResourceException("Clan code already exists: " + request.getCode());
        }
        User creator = clanAuthorization.caller();
        Clan clan = clanMapper.toEntity(request);
        clan.setOwner(creator);
        Clan savedClan = clanRepository.saveAndFlush(clan);
        ClanRole leader = roleRepository.save(ClanRole.builder()
                .clan(savedClan).code(ClanRoleType.LEADER).name("Leader").build());
        roleRepository.save(ClanRole.builder()
                .clan(savedClan).code(ClanRoleType.MEMBER).name("Member").build());
        membershipRepository.save(ClanMembership.builder()
                .clan(savedClan).user(creator).role(leader)
                .status(MembershipStatus.ACTIVE).joinedAt(LocalDateTime.now()).build());
        return clanMapper.toResponse(savedClan);
    }

    @Override
    public ClanResponse getClanById(Long id) {
        return clanRepository.findById(id).map(clanMapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Clan", id));
    }

    @Override
    public PageResponse<ClanResponse> getAllClans(Pageable pageable) {
        return PageResponse.from(clanRepository.findAll(pageable).map(clanMapper::toResponse));
    }

    @Override
    @Transactional
    public ClanResponse updateClan(Long id, UpdateClanRequest r) {
        Clan c = clanRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Clan", id));
        clanAuthorization.requireOwner(c);
        if (r.getName() != null) c.setName(r.getName());
        if (r.getDescription() != null) c.setDescription(r.getDescription());
        if (r.getAvatarUrl() != null) c.setAvatarUrl(r.getAvatarUrl());
        if (r.getCoverUrl() != null) c.setCoverUrl(r.getCoverUrl());
        return clanMapper.toResponse(clanRepository.save(c));
    }

    @Override
    @Transactional
    public void deleteClan(Long id) {
        Clan c = clanRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Clan", id));
        clanAuthorization.requireOwner(c);
        // New clans always have an owner membership and leader role. Blind entity
        // delete would violate FKs or cascade unrelated genealogy data. Separate
        // lifecycle/dependency-safe delete task required.
        throw new BusinessException("CLAN_DELETE_BLOCKED",
                "Clan deletion requires dependency-aware cleanup", HttpStatus.CONFLICT);
    }

    @Override
    @Transactional
    public MembershipResponse addMember(Long clanId, AddClanMemberRequest request) {
        Clan c = clanRepository.findById(clanId).orElseThrow(() -> new ResourceNotFoundException("Clan", clanId));
        clanAuthorization.requireOwner(c);
        Long userId = request.getUserId();
        User u = userRepository.findById(userId).orElseThrow(() -> new ResourceNotFoundException("User", userId));
        membershipRepository.findByUserIdAndClanId(userId, clanId)
                .ifPresent(existing -> { throw membershipConflict(existing.getStatus()); });
        ClanRole role;
        if (request.getRoleId() == null) {
            role = roleRepository.findByClanIdAndCode(clanId, ClanRoleType.MEMBER)
                    .orElseThrow(() -> new ResourceNotFoundException("Default MEMBER role for clan", clanId));
        } else {
            role = roleRepository.findById(request.getRoleId())
                    .orElseThrow(() -> new ResourceNotFoundException("ClanRole", request.getRoleId()));
            if (!role.getClan().getId().equals(clanId)) {
                throw new ValidationException("Role " + request.getRoleId() + " does not belong to clan " + clanId);
            }
        }
        ClanMembership m = ClanMembership.builder().clan(c).user(u).role(role)
                .status(MembershipStatus.ACTIVE).joinedAt(LocalDateTime.now()).build();
        try {
            return clanMapper.toMembershipResponse(membershipRepository.saveAndFlush(m));
        } catch (DataIntegrityViolationException ex) {
            if (isMembershipUniqueViolation(ex)) {
                throw membershipConflict(MembershipStatus.ACTIVE);
            }
            throw ex;
        }
    }

    @Override
    public ClanMemberCandidateResponse findMemberCandidate(Long clanId, String email) {
        Clan clan = clanRepository.findById(clanId)
                .orElseThrow(() -> new ResourceNotFoundException("Clan", clanId));
        clanAuthorization.requireOwner(clan);

        String normalizedEmail = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
        if (!validator.validate(new CandidateEmail(normalizedEmail)).isEmpty()) {
            throw new ValidationException("Valid email is required");
        }

        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new ResourceNotFoundException("Member candidate not found"));
        ClanMembership membership = membershipRepository.findByUserIdAndClanId(user.getId(), clanId)
                .orElse(null);
        ClanRole role = membership == null ? null : membership.getRole();
        return ClanMemberCandidateResponse.builder()
                .userId(user.getId())
                .fullName(user.getFullName())
                .email(user.getEmail())
                .avatarUrl(user.getAvatarUrl())
                .alreadyMember(membership != null)
                .membershipStatus(membership == null ? null : membership.getStatus())
                .roleId(role == null ? null : role.getId())
                .roleName(role == null ? null : role.getName())
                .build();
    }

    private BusinessException membershipConflict(MembershipStatus status) {
        if (status == null) {
            return new BusinessException("MEMBERSHIP_EXISTS", "Membership already exists", HttpStatus.CONFLICT);
        }
        return switch (status) {
            case ACTIVE -> new BusinessException("ALREADY_MEMBER", "User is already an active clan member", HttpStatus.CONFLICT);
            case PENDING -> new BusinessException("MEMBERSHIP_PENDING", "Clan membership is pending", HttpStatus.CONFLICT);
            case BANNED -> new BusinessException("MEMBERSHIP_BANNED", "Clan membership is banned", HttpStatus.CONFLICT);
            case REMOVED -> new BusinessException("MEMBERSHIP_REMOVED", "Clan membership was removed", HttpStatus.CONFLICT);
            case INACTIVE -> new BusinessException("MEMBERSHIP_INACTIVE", "Clan membership is inactive", HttpStatus.CONFLICT);
        };
    }

    private boolean isMembershipUniqueViolation(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException constraint
                    && UNIQUE_VIOLATION_SQL_STATE.equals(constraint.getSQLState())
                    && constraint.getConstraintName() != null
                    && constraint.getConstraintName().toLowerCase(Locale.ROOT)
                            .contains(MEMBERSHIP_UNIQUE_CONSTRAINT)) {
                return true;
            }
            if (cause instanceof SQLException sql
                    && UNIQUE_VIOLATION_SQL_STATE.equals(sql.getSQLState())
                    && sql.getMessage() != null
                    && sql.getMessage().toLowerCase(Locale.ROOT).contains(MEMBERSHIP_UNIQUE_CONSTRAINT)) {
                return true;
            }
        }
        return false;
    }

    @Override
    @Transactional
    public MembershipResponse assignRole(Long clanId, Long userId, AssignRoleRequest req) {
        Clan clan = clanRepository.findById(clanId)
                .orElseThrow(() -> new ResourceNotFoundException("Clan", clanId));
        clanAuthorization.requireOwner(clan);
        ClanMembership m = membershipRepository.findByUserIdAndClanId(userId, clanId)
                .orElseThrow(() -> new ResourceNotFoundException("Membership user " + userId + " clan " + clanId));
        ClanRole role = roleRepository.findById(req.getRoleId())
                .orElseThrow(() -> new ResourceNotFoundException("ClanRole", req.getRoleId()));
        if (!role.getClan().getId().equals(clanId)) {
            throw new ValidationException("Role " + req.getRoleId() + " does not belong to clan " + clanId);
        }
        m.setRole(role);
        return clanMapper.toMembershipResponse(membershipRepository.save(m));
    }

    @Override
    public PageResponse<MembershipResponse> getMembers(Long clanId, MembershipStatus status, Pageable pageable) {
        Clan clan = clanRepository.findById(clanId)
                .orElseThrow(() -> new ResourceNotFoundException("Clan", clanId));
        clanAuthorization.requireOwner(clan);
        if (status != null) {
            return PageResponse.from(membershipRepository.findByClanIdAndStatus(clanId, status, pageable)
                    .map(clanMapper::toMembershipResponse));
        }
        return PageResponse.from(membershipRepository.findByClanId(clanId, pageable)
                .map(clanMapper::toMembershipResponse));
    }

    @Override
    public List<ClanRoleResponse> getRoles(Long clanId) {
        Clan clan = clanRepository.findById(clanId)
                .orElseThrow(() -> new ResourceNotFoundException("Clan", clanId));
        clanAuthorization.requireOwner(clan);
        return roleRepository.findByClanId(clanId).stream().map(clanMapper::toRoleResponse).toList();
    }

    @Override
    @Transactional
    public ClanRoleResponse createRole(CreateClanRoleRequest request) {
        Clan clan = clanRepository.findById(request.getClanId())
                .orElseThrow(() -> new ResourceNotFoundException("Clan", request.getClanId()));
        clanAuthorization.requireOwner(clan);
        if (roleRepository.existsByClanIdAndCode(request.getClanId(), request.getCode())) {
            throw new DuplicateResourceException("Role " + request.getCode() + " already exists in clan " + request.getClanId());
        }
        ClanRole role = clanMapper.toRoleEntity(request);
        role.setClan(clan);
        if (role.getName() == null) {
            role.setName(request.getCode().name());
        }
        return clanMapper.toRoleResponse(roleRepository.save(role));
    }
}
