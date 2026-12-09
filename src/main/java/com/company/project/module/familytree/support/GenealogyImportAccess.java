package com.company.project.module.familytree.support;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.GenealogyImport;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.familytree.repository.GenealogyImportRepository;
import com.company.project.module.user.enums.UserStatus;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class GenealogyImportAccess {
    private final ClanRepository clans;
    private final FamilyTreeRepository trees;
    private final GenealogyImportRepository imports;
    private final ClanAuthorization caller;
    private final EntityManager em;

    public Clan clan(Long id) {
        return clans.findById(id).orElseThrow(() -> new ResourceNotFoundException("Clan", id));
    }

    public FamilyTree tree(Long id) {
        return trees.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyTree", id));
    }

    public void lock(Long source, Long target) {
        for (Long id : List.of(source, target).stream().distinct().sorted().toList()) {
            clans.lockId(id).orElseThrow(() -> new ResourceNotFoundException("Clan", id));
            em.refresh(clan(id), LockModeType.PESSIMISTIC_WRITE);
        }
        var actor = caller.caller();
        em.refresh(actor, LockModeType.PESSIMISTIC_READ);
        if (actor.getStatus() != UserStatus.ACTIVE) {
            throw new AccessDeniedException("Active owner required");
        }
        for (var owner :
                List.of(clan(source), clan(target)).stream()
                        .map(Clan::getOwner)
                        .filter(Objects::nonNull)
                        .distinct()
                        .sorted(Comparator.comparing(u -> u.getId()))
                        .toList()) {
            em.refresh(owner, LockModeType.PESSIMISTIC_READ);
        }
    }

    public GenealogyImport request(Long id, boolean write) {
        caller.caller();
        var r =
                imports.findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("GenealogyImport", id));
        if (write) {
            lock(r.getSourceClanId(), r.getTargetClanId());
            em.refresh(r, LockModeType.PESSIMISTIC_WRITE);
        }
        Long actor = caller.callerId();
        if (!owner(clan(r.getSourceClanId()), actor) && !owner(clan(r.getTargetClanId()), actor)) {
            throw new ResourceNotFoundException("GenealogyImport", id);
        }
        return r;
    }

    public boolean current(GenealogyImport r) {
        Clan s = clan(r.getSourceClanId()), t = clan(r.getTargetClanId());
        return owner(s, r.getSourceOwnerId())
                && owner(t, r.getTargetOwnerId())
                && s.getOwnershipVersion() == r.getSourceOwnerEpoch()
                && t.getOwnershipVersion() == r.getTargetOwnerEpoch();
    }

    public void side(GenealogyImport r, String side) {
        if (side == null || !List.of("SOURCE", "TARGET").contains(side)) {
            throw new AccessDeniedException("Specify import side");
        }
        caller.requireOwner(
                clan(side.equals("SOURCE") ? r.getSourceClanId() : r.getTargetClanId()));
    }

    public void mutable(GenealogyImport r, long version) {
        if (r.getVersion() != version) {
            conflict("VERSION_CONFLICT");
        }
        if (!current(r)) {
            conflict("IMPORT_OWNERSHIP_CHANGED");
        }
        if (!List.of("INVITED", "REVIEW").contains(r.getStatus())) {
            conflict("IMPORT_TERMINAL");
        }
    }

    public static boolean owner(Clan clan, Long id) {
        return clan.getOwner() != null && Objects.equals(clan.getOwner().getId(), id);
    }

    public static void conflict(String code) {
        throw new GenealogyException(
                code, "Genealogy import conflicts with current data", HttpStatus.CONFLICT);
    }
}
