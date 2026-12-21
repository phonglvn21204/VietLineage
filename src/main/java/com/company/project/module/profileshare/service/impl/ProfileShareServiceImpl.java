package com.company.project.module.profileshare.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.exception.UnauthorizedException;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.MemberAccountLink;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.familytree.support.GenealogyAudit;
import com.company.project.module.profileshare.dto.request.ProfileShareRequest;
import com.company.project.module.profileshare.dto.response.ProfileShareResponse;
import com.company.project.module.profileshare.dto.response.PublicProfileResponse;
import com.company.project.module.profileshare.entity.ProfileShare;
import com.company.project.module.profileshare.mapper.ProfileShareMapper;
import com.company.project.module.profileshare.repository.ProfileShareRepository;
import com.company.project.module.profileshare.service.ProfileShareService;
import com.company.project.module.profileshare.validator.ProfileShareInput;
import com.company.project.module.profileshare.support.GuestProfileToken;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.repository.WebsiteThemeRepository;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.support.WebsiteSharingPolicy;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class ProfileShareServiceImpl implements ProfileShareService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final ProfileShareRepository shares;
    private final FamilyMemberRepository members;
    private final FamilyTreeRepository trees;
    private final MemberAccountLinkRepository links;
    private final ClanMembershipRepository memberships;
    private final UserRepository users;
    private final ClanAuthorization caller;
    private final FamilyTreeAuthorization auth;
    private final GenealogyAudit audit;
    private final ProfileShareMapper mapper;
    private final GuestProfileToken guestProfileToken;
    private final ClanWebsiteRepository websites;
    private final WebsiteThemeRepository websiteThemes;
    private final WebsiteSharingPolicy websitePolicy;
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public ProfileShareResponse memberSettings(Long treeId, Long memberId) {
        authorize(member(treeId, memberId), false);
        return response(shares.findByMemberId(memberId).orElse(null), null);
    }

    @Override
    @Transactional
    public ProfileShareResponse shareMember(Long treeId, Long memberId, ProfileShareRequest request) {
        lockTree(treeId);
        FamilyMember member = member(treeId, memberId);
        MemberAccountLink selfLink = authorize(member, true);
        if (!eligible(member)) {
            throw conflict("PROFILE_NOT_SHAREABLE");
        }
        if (!Objects.equals(request.expectedMemberVersion(), member.getVersion())) {
            throw conflict("VERSION_CONFLICT");
        }
        boolean self = selfLink != null || confirmedSelf(member, caller.callerId()) != null;
        if (!self && member.getLifeStatus() != LifeStatus.DECEASED && !request.consentConfirmed()) {
            throw conflict("PROFILE_SHARE_CONSENT_REQUIRED");
        }
        ProfileShare row = shares.findByMemberId(memberId).orElse(null);
        checkVersion(row, request.expectedVersion());
        if (row == null) {
            row = new ProfileShare();
            row.setMember(member);
        }
        row.setMemberVersion(member.getVersion());
        row.setAccountLink(selfLink);
        ProfileShareResponse result = issue(row, request);
        audit.record(member.getFamilyTree(), "PROFILE_SHARE_CREATE", "MEMBER", memberId, null, row.getVersion());
        return result;
    }

    @Override
    @Transactional
    public ProfileShareResponse revokeMember(Long treeId, Long memberId, Long version) {
        lockTree(treeId);
        FamilyMember member = member(treeId, memberId);
        authorize(member, false);
        ProfileShare row = shares.findByMemberId(memberId).orElse(null);
        checkVersion(row, version);
        revoke(row);
        audit.record(member.getFamilyTree(), "PROFILE_SHARE_REVOKE", "MEMBER", memberId, version,
                row == null ? null : row.getVersion());
        return response(row, null);
    }

    @Override
    public ProfileShareResponse selfSettings() {
        return response(shares.findByUserId(caller.caller().getId()).orElse(null), null);
    }

    @Override
    @Transactional
    public ProfileShareResponse shareSelf(ProfileShareRequest request) {
        User user = lockSelf();
        ProfileShare row = shares.findByUserId(user.getId()).orElse(null);
        checkVersion(row, request.expectedVersion());
        if (row == null) {
            row = new ProfileShare();
            row.setUser(user);
        }
        return issue(row, request);
    }

    @Override
    @Transactional
    public ProfileShareResponse revokeSelf(Long version) {
        User user = lockSelf();
        ProfileShare row = shares.findByUserId(user.getId()).orElse(null);
        checkVersion(row, version);
        revoke(row);
        return response(row, null);
    }

    @Override
    public PublicProfileResponse resolve(String token) {
        if (!ProfileShareInput.token(token)) {
            throw unavailable();
        }
        GuestProfileToken.Claims guest = guestProfileToken.read(token);
        if (guest != null) return resolveGuest(guest);
        ProfileShare row = shares.findByTokenHash(hash(token)).orElseThrow(this::unavailable);
        if (!active(row)) {
            throw unavailable();
        }
        return mapper.publicProfile(row);
    }

    private PublicProfileResponse resolveGuest(GuestProfileToken.Claims guest) {
        FamilyMember member = members.findByIdAndFamilyTreeId(guest.memberId(), guest.treeId())
                .orElseThrow(this::unavailable);
        if (!eligible(member)) throw unavailable();
        var tree = member.getFamilyTree();
        var website = websites.findByClanId(tree.getClan().getId()).orElseThrow(this::unavailable);
        var owner = tree.getClan().getOwner();
        websitePolicy.requireApproved();
        if (owner == null || owner.getStatus() != UserStatus.ACTIVE
                || !Boolean.TRUE.equals(website.getIsPublished())
                || website.getVisibility() == WebsiteVisibility.PRIVATE
                || website.getVisibility() == WebsiteVisibility.PUBLIC && websitePolicy.publicDisabled()
                || !Objects.equals(website.getPublishedOwnerId(), owner.getId())
                || website.getPublishedAt() == null
                || !Objects.equals(website.getPublishedAudienceEpoch(), website.getAudienceEpoch())
                || website.getAudienceEpoch() != guest.audienceEpoch()
                || !websiteThemes.existsByCode(website.getTheme())
                || !selectedGuestTree(website.getSelectionJson(), guest.treeId())) {
            throw unavailable();
        }
        ProfileShare projection = new ProfileShare();
        projection.setMember(member);
        projection.setSelectedFields("fullName,avatarUrl,gender,birthDate,deathDate,hometown,biography");
        return mapper.publicProfile(projection);
    }

    private boolean selectedGuestTree(String selectionJson, long treeId) {
        if (selectionJson == null) return false;
        try {
            JsonNode ids = JSON.readTree(selectionJson).path("guestTreeIds");
            if (!ids.isArray()) return false;
            for (JsonNode id : ids) if (id.isIntegralNumber() && id.longValue() == treeId) return true;
            return false;
        } catch (Exception ex) {
            return false;
        }
    }

    private ProfileShareResponse issue(ProfileShare row, ProfileShareRequest request) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        row.setCreatedBy(caller.caller());
        row.setTokenHash(hash(token));
        row.setSelectedFields(String.join(",", new TreeSet<>(request.fields())));
        row.setExpiresAt(request.expiresAt());
        row.setConsentConfirmed(request.consentConfirmed());
        shares.saveAndFlush(row);
        return response(row, "/shared/profiles/" + token);
    }

    private void revoke(ProfileShare row) {
        if (row != null) {
            row.setTokenHash(null);
            shares.flush();
        }
    }

    private void checkVersion(ProfileShare row, Long version) {
        if (!Objects.equals(row == null ? null : row.getVersion(), version)) {
            throw conflict("VERSION_CONFLICT");
        }
    }

    private ProfileShareResponse response(ProfileShare row, String path) {
        return row == null ? new ProfileShareResponse(null, false, Set.of(), null, null)
                : new ProfileShareResponse(row.getVersion(), active(row), mapper.fields(row), row.getExpiresAt(), path);
    }

    private FamilyMember member(Long treeId, Long memberId) {
        return members.findByIdAndFamilyTreeId(memberId, treeId)
                .orElseThrow(() -> new ResourceNotFoundException("Profile unavailable"));
    }

    private void lockTree(Long treeId) {
        trees.lockClanByTreeId(treeId).orElseThrow(() -> new ResourceNotFoundException("Profile unavailable"));
        trees.findOneById(treeId).orElseThrow(() -> new ResourceNotFoundException("Profile unavailable"));
    }

    private User lockSelf() {
        return users.findLockedById(caller.callerId()).filter(u -> u.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(() -> new UnauthorizedException("Active user required"));
    }

    private MemberAccountLink authorize(FamilyMember member, boolean publishing) {
        User user = caller.caller();
        if (auth.isOwner(member.getFamilyTree().getClan())) {
            return null;
        }
        MemberAccountLink link = confirmedSelf(member, user.getId());
        if (link == null) {
            throw new AccessDeniedException("Only the clan owner or confirmed profile owner can manage sharing");
        }
        if (publishing) {
            auth.requireMemberRead(member);
        }
        return link;
    }

    private MemberAccountLink confirmedSelf(FamilyMember member, Long userId) {
        return links.findByMemberIdAndStatus(member.getId(), AccountLinkStatus.CONFIRMED).stream()
                .filter(link -> link.getConfirmedUser() != null && link.getConfirmedMember() != null
                        && userId.equals(link.getConfirmedUser().getId())
                        && userId.equals(link.getTargetUser().getId())
                        && member.getId().equals(link.getConfirmedMember().getId())
                        && member.getFamilyTree().getId().equals(link.getFamilyTree().getId()))
                .findFirst().orElse(null);
    }

    private boolean eligible(FamilyMember member) {
        return member.getVisibility() == GenealogyVisibility.MEMBERS_ONLY && !member.isArchived()
                && !member.isErasurePending() && !member.isDirectIdentifiersRemoved()
                && member.getMergedInto() == null && !member.isUnknownName();
    }

    private boolean active(ProfileShare row) {
        if (row.getTokenHash() == null || row.getCreatedBy().getStatus() != UserStatus.ACTIVE
                || row.getExpiresAt() != null && !row.getExpiresAt().isAfter(Instant.now())) {
            return false;
        }
        if (row.getMember() == null) {
            return row.getUser().getStatus() == UserStatus.ACTIVE;
        }
        FamilyMember member = row.getMember();
        if (!eligible(member) || !Objects.equals(row.getMemberVersion(), member.getVersion())) {
            return false;
        }
        var clan = member.getFamilyTree().getClan();
        if (clan.getOwner() == null || clan.getOwner().getStatus() != UserStatus.ACTIVE) {
            return false;
        }
        if (row.getAccountLink() == null) {
            return clan.getOwner().getId().equals(row.getCreatedBy().getId());
        }
        var current = confirmedSelf(member, row.getCreatedBy().getId());
        return current != null && current.getId().equals(row.getAccountLink().getId())
                && (clan.getOwner().getId().equals(row.getCreatedBy().getId())
                    || memberships.existsByUserIdAndClanIdAndStatus(row.getCreatedBy().getId(),
                            clan.getId(), MembershipStatus.ACTIVE));
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private BusinessException conflict(String code) {
        return new BusinessException(code, "Profile sharing requires current permissions, consent and version", HttpStatus.CONFLICT);
    }

    private ResourceNotFoundException unavailable() {
        return new ResourceNotFoundException("Shared profile unavailable");
    }
}
