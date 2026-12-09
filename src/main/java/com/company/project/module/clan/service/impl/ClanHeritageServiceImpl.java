package com.company.project.module.clan.service.impl;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.dto.request.ClanHeritagePatch;
import com.company.project.module.clan.dto.response.ClanHeritageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanHeritageLocation;
import com.company.project.module.clan.entity.ClanHeritageProfile;
import com.company.project.module.clan.enums.HeritageLocationKind;
import com.company.project.module.clan.mapper.ClanHeritageMapper;
import com.company.project.module.clan.repository.ClanHeritageLocationRepository;
import com.company.project.module.clan.repository.ClanHeritageProfileRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.clan.service.ClanHeritageService;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.location.dto.response.LocationResponse;
import com.company.project.module.location.entity.Location;
import com.company.project.module.location.enums.LocationVisibility;
import com.company.project.module.location.repository.LocationRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class ClanHeritageServiceImpl implements ClanHeritageService {
    private final ClanHeritageProfileRepository profiles;
    private final ClanHeritageLocationRepository references;
    private final FamilyMemberRepository members;
    private final LocationRepository locations;
    private final FamilyTreeAuthorization authorization;
    private final ClanAuthorization caller;
    private final ClanHeritageMapper mapper;
    private final AuditLogService audit;
    private final EntityManager em;

    @Override
    public ClanHeritageResponse get(Long clanId) {
        caller.caller();
        Clan clan = authorization.readClan(clanId);
        return response(clan, profiles.findByClanId(clanId).orElseGet(() -> empty(clan)));
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ClanHeritageResponse patch(Long clanId, ClanHeritagePatch request) {
        caller.caller();
        Clan clan = authorization.lockClanForWrite(clanId);
        ClanHeritageProfile profile = profiles.findByClanId(clanId).orElseGet(() -> profiles.saveAndFlush(empty(clan)));
        if (profile.getVersion() != request.expectedVersion()) {
            throw new BusinessException("VERSION_CONFLICT", "Heritage profile has changed", HttpStatus.CONFLICT);
        }
        FamilyMember founder = profile.getFounderMember();
        if (request.has("founderMemberId")) {
            founder = request.founderMemberId() == null ? null
                    : members.findByIdAndFamilyTreeClanId(request.founderMemberId(), clanId)
                    .filter(ClanHeritageServiceImpl::available)
                    .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", request.founderMemberId()));
        }
        // Resolve every reference before changing the link set; a failure rolls back the whole patch.
        List<Location> temples = resolve(clanId, request.templeLocationIds());
        List<Location> tombs = resolve(clanId, request.tombLocationIds());
        if (request.has("templeLocationIds")) {
            replace(profile, HeritageLocationKind.ANCESTRAL_TEMPLE, temples);
        }
        if (request.has("tombLocationIds")) {
            replace(profile, HeritageLocationKind.ANCESTRAL_TOMB, tombs);
        }
        profile.setFounderMember(founder);
        if (request.has("originHistory")) {
            profile.setOriginHistory(request.originHistory());
        }
        if (request.has("ancestralHomeland")) {
            profile.setAncestralHomeland(request.ancestralHomeland());
        }
        if (request.has("founderNote")) {
            profile.setFounderNote(request.founderNote());
        }
        if (request.has("ancestralAnniversary")) {
            profile.setAncestralAnniversary(request.ancestralAnniversary());
        }
        if (request.has("sourceNote")) {
            profile.setSourceNote(request.sourceNote());
        }
        profile.setConfigured(true);
        profile.setUpdatedAt(LocalDateTime.now());
        profiles.flush();
        audit.append(new AuditEntry(caller.callerId(), "CLAN_HERITAGE_UPDATE", "CLAN_HERITAGE_PROFILE",
                profile.getId(), Map.of("clanId", clanId, "version", profile.getVersion())));
        return response(clan, profile);
    }

    private List<Location> resolve(Long clanId, List<Long> ids) {
        List<Location> result = new ArrayList<>();
        for (Long id : ids.stream().sorted().toList()) {
            Location location = locations.findByIdAndClanId(id, clanId)
                    .orElseThrow(() -> new ResourceNotFoundException("Location", id));
            em.refresh(location, LockModeType.PESSIMISTIC_READ);
            result.add(location);
        }
        return result;
    }

    private void replace(ClanHeritageProfile profile, HeritageLocationKind kind, List<Location> values) {
        references.deleteAll(references.findByProfileIdAndKind(profile.getId(), kind));
        references.flush();
        for (Location location : values) {
            ClanHeritageLocation link = new ClanHeritageLocation();
            link.setProfile(profile);
            link.setLocation(location);
            link.setKind(kind);
            references.save(link);
        }
    }

    private ClanHeritageResponse response(Clan clan, ClanHeritageProfile profile) {
        boolean owner = authorization.isOwner(clan);
        FamilyMember founder = profile.getFounderMember();
        if (founder != null && (!available(founder)
                || !owner && founder.getVisibility() != GenealogyVisibility.MEMBERS_ONLY)) {
            founder = null;
        }
        List<ClanHeritageLocation> links = profile.getId() == null ? List.of()
                : references.findByProfileIdOrderById(profile.getId());
        return mapper.response(clan.getId(), profile, founder,
                visibleLocations(links, HeritageLocationKind.ANCESTRAL_TEMPLE, owner),
                visibleLocations(links, HeritageLocationKind.ANCESTRAL_TOMB, owner));
    }

    private List<LocationResponse> visibleLocations(List<ClanHeritageLocation> links, HeritageLocationKind kind,
            boolean owner) {
        return links.stream().filter(link -> link.getKind() == kind).map(ClanHeritageLocation::getLocation)
                .filter(location -> owner || location.getVisibility() != LocationVisibility.PRIVATE)
                .sorted(Comparator.comparing(Location::getId)).map(LocationResponse::from).toList();
    }

    private static boolean available(FamilyMember member) {
        return !member.isArchived() && member.getMergedInto() == null && !member.isErasurePending()
                && !member.isDirectIdentifiersRemoved();
    }

    private ClanHeritageProfile empty(Clan clan) {
        ClanHeritageProfile profile = new ClanHeritageProfile();
        profile.setClan(clan);
        return profile;
    }
}
