package com.company.project.module.clan.service.impl;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.DuplicateResourceException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.exception.ValidationException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.dto.request.*;
import com.company.project.module.clan.dto.response.ClanMemberCandidateResponse;
import com.company.project.module.clan.dto.response.ClanResponse;
import com.company.project.module.clan.dto.response.ClanRoleResponse;
import com.company.project.module.clan.dto.response.MembershipResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.mapper.ClanMapper;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.clan.service.ClanService;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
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
    private final EntityManager em;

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
        ClanRole administrator = roleRepository.save(ClanRole.builder()
                .clan(savedClan).code(ClanRoleType.CLAN_ADMINISTRATOR).name("Clan Administrator").build());
        roleRepository.save(ClanRole.builder()
                .clan(savedClan).code(ClanRoleType.CLAN_MEMBER).name("Clan Member").build());
        membershipRepository.save(ClanMembership.builder()
                .clan(savedClan).user(creator).role(administrator)
                .status(MembershipStatus.ACTIVE).joinedAt(LocalDateTime.now()).build());
        return clanMapper.toResponse(savedClan);
    }

    @Override
    public ClanResponse getClanById(Long id) {
        Long userId = clanAuthorization.caller().getId();
        Clan clan = clanRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Clan", id));
        if ((clan.getOwner() == null || !userId.equals(clan.getOwner().getId()))
                && !membershipRepository.existsByUserIdAndClanIdAndStatus(userId, id, MembershipStatus.ACTIVE)) {
            throw new ResourceNotFoundException("Clan", id);
        }
        ClanResponse response = clanMapper.toResponse(clan);
        boolean owner = clan.getOwner() != null && userId.equals(clan.getOwner().getId());
        boolean manager = membershipRepository.findByUserIdAndClanId(userId, id)
                .filter(m -> m.getStatus() == MembershipStatus.ACTIVE)
                .map(m -> m.getRole() != null && m.getRole().getCode() == ClanRoleType.CLAN_MANAGER)
                .orElse(false);
        response.setCanManageMemberProfiles(owner || manager);
        response.setCanManageEvents(owner || manager);
        response.setCanManagePosts(owner || manager);
        return response;
    }

    @Override
    public PageResponse<ClanResponse> getAllClans(Pageable pageable) {
        return PageResponse.from(clanRepository.findAccessibleByUserId(
                clanAuthorization.caller().getId(), pageable).map(clanMapper::toResponse));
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
                .ifPresent(existing -> {
                    throw membershipConflict(existing.getStatus());
                });
        ClanRole role;
        if (request.getRoleId() == null) {
            role = roleRepository.findByClanIdAndCode(clanId, ClanRoleType.CLAN_MEMBER)
                    .orElseThrow(() -> new ResourceNotFoundException("Default CLAN_MEMBER role for clan", clanId));
        } else {
            role = roleRepository.findById(request.getRoleId())
                    .orElseThrow(() -> new ResourceNotFoundException("ClanRole", request.getRoleId()));
            if (!role.getClan().getId().equals(clanId)) {
                throw new ValidationException("Role " + request.getRoleId() + " does not belong to clan " + clanId);
            }
            if (role.getCode() == ClanRoleType.CLAN_ADMINISTRATOR) {
                throw new BusinessException("CLAN_OWNER_ROLE_RESERVED",
                        "Transfer ownership to grant the administrator role", HttpStatus.CONFLICT);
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
            case ACTIVE ->
                    new BusinessException("ALREADY_MEMBER", "User is already an active clan member", HttpStatus.CONFLICT);
            case PENDING ->
                    new BusinessException("MEMBERSHIP_PENDING", "Clan membership is pending", HttpStatus.CONFLICT);
            case BANNED -> new BusinessException("MEMBERSHIP_BANNED", "Clan membership is banned", HttpStatus.CONFLICT);
            case REMOVED ->
                    new BusinessException("MEMBERSHIP_REMOVED", "Clan membership was removed", HttpStatus.CONFLICT);
            case INACTIVE ->
                    new BusinessException("MEMBERSHIP_INACTIVE", "Clan membership is inactive", HttpStatus.CONFLICT);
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
        if (role.getCode() == ClanRoleType.CLAN_ADMINISTRATOR || clan.getOwner() != null
                && userId.equals(clan.getOwner().getId())) {
            throw new BusinessException("CLAN_OWNER_ROLE_RESERVED",
                    "Only ownership transfer may change the administrator role", HttpStatus.CONFLICT);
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
        if (request.getCode() == ClanRoleType.CLAN_ADMINISTRATOR) {
            throw new BusinessException("CLAN_OWNER_ROLE_RESERVED",
                    "The administrator role is reserved for the current clan owner", HttpStatus.CONFLICT);
        }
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

    @Override
    @Transactional
    public ClanResponse transferOwnership(Long id, TransferClanOwnershipRequest request) {
        if (request == null || request.getNewOwnerUserId() == null) {
            throw new ValidationException("New owner user ID is required");
        }
        Clan clan = clanRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Clan", id));
        em.refresh(clan, LockModeType.PESSIMISTIC_WRITE);
        clanAuthorization.requireOwner(clan);
        User currentOwner = clan.getOwner();
        Long newOwnerId = request.getNewOwnerUserId();

        if (currentOwner.getId().equals(newOwnerId)) {
            throw new BusinessException("CLAN_OWNER_SAME_USER",
                    "Cannot transfer clan ownership to the current owner", HttpStatus.BAD_REQUEST);
        }

        User newOwner = userRepository.findById(newOwnerId)
                .orElseThrow(() -> new ResourceNotFoundException("User", newOwnerId));
        if (newOwner.getStatus() != com.company.project.module.user.enums.UserStatus.ACTIVE) {
            throw new BusinessException("NEW_OWNER_NOT_ACTIVE",
                    "New owner must be an active user", HttpStatus.BAD_REQUEST);
        }

        ClanMembership newOwnerMembership = membershipRepository.findByUserIdAndClanId(newOwnerId, id)
                .filter(m -> m.getStatus() == MembershipStatus.ACTIVE)
                .orElseThrow(() -> new BusinessException("NEW_OWNER_NOT_CLAN_MEMBER",
                        "New owner must be an active member of this clan", HttpStatus.BAD_REQUEST));

        ClanRole adminRole = roleRepository.findByClanIdAndCode(id, ClanRoleType.CLAN_ADMINISTRATOR)
                .orElseGet(() -> roleRepository.save(ClanRole.builder()
                        .clan(clan).code(ClanRoleType.CLAN_ADMINISTRATOR).name("Clan Administrator").build()));

        newOwnerMembership.setRole(adminRole);
        membershipRepository.save(newOwnerMembership);

        ClanRole memberRole = roleRepository.findByClanIdAndCode(id, ClanRoleType.CLAN_MEMBER)
                .orElseGet(() -> roleRepository.save(ClanRole.builder()
                        .clan(clan).code(ClanRoleType.CLAN_MEMBER).name("Clan Member").build()));
        membershipRepository.findByUserIdAndClanId(currentOwner.getId(), id)
                .ifPresentOrElse(m -> {
                    m.setRole(memberRole);
                    membershipRepository.save(m);
                }, () -> {
                    membershipRepository.save(ClanMembership.builder()
                            .clan(clan).user(currentOwner).role(memberRole)
                            .status(MembershipStatus.ACTIVE).joinedAt(LocalDateTime.now()).build());
                });

        clan.setOwner(newOwner);
        Clan savedClan = clanRepository.save(clan);
        log.info("Clan {} ownership transferred from user {} to user {}", id, currentOwner.getId(), newOwnerId);
        return clanMapper.toResponse(savedClan);
    }

    private record CandidateEmail(@NotBlank @Email @Size(max = 255) String value) {
    }
}

