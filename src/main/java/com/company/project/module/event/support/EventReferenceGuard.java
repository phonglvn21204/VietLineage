package com.company.project.module.event.support;

import com.company.project.module.event.entity.Event;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.model.EventReferences;
import com.company.project.module.event.model.EventValues;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.location.entity.Location;
import com.company.project.module.location.enums.LocationVisibility;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

@Component
@RequiredArgsConstructor
public class EventReferenceGuard {
    private final FamilyMemberRepository members;
    private final FamilyTreeRepository trees;
    private final EventRepository events;
    private final EntityManager em;
    private final ClanRepository clans;

    public Set<Long> lockTrees(Long clanId, Long eventId, Long candidateMemberId) {
        clans.lockId(clanId).orElseThrow(EventAuthorization::notFound);
        Set<Long> ids = new TreeSet<>();
        Long currentTreeId = null;
        if (eventId != null) {
            events.findBranchTreeId(clanId, eventId).ifPresent(ids::add);
            currentTreeId = events.findRelatedTreeId(clanId, eventId).orElse(null);
            if (currentTreeId != null) {
                ids.add(currentTreeId);
            }
        }
        if (candidateMemberId != null) {
            ids.add(members.findTreeId(candidateMemberId).orElseThrow(EventException::invalidReference));
        }
        // Genealogy merge/erasure take the tree lock before touching their related Events.
        for (Long id : ids) {
            FamilyTree tree = trees.findOneById(id).orElseThrow(EventException::invalidReference);
            if (!clanId.equals(tree.getClan().getId())) {
                if (id.equals(currentTreeId)) {
                    throw EventAuthorization.notFound();
                }
                throw EventException.invalidReference();
            }
        }
        return ids;
    }

    public void requireCurrent(Event event, Set<Long> lockedTrees) {
        if (event.getBranch() != null && (!event.getBranch().getTree().getClan().getId().equals(event.getClan().getId())
                || !lockedTrees.contains(event.getBranch().getTree().getId()))) {
            throw EventException.versionConflict();
        }
        FamilyMember member = event.getRelatedMember();
        if (member != null) {
            if (!event.getClan().getId().equals(member.getFamilyTree().getClan().getId())) {
                throw EventAuthorization.notFound();
            }
            if (!lockedTrees.contains(member.getFamilyTree().getId())) {
                throw EventException.versionConflict();
            }
            if (member.isErasurePending() || member.isDirectIdentifiersRemoved()) {
                throw EventException.privacyHold();
            }
        }
        if (event.getLocation() != null) {
            // Do not initialize Location before resolve's first-touch row lock (stale entity risk).
            Long locationClanId = em.createQuery("select l.clan.id from Location l where l.id = :id", Long.class)
                    .setParameter("id", event.getLocation().getId()).getResultStream().findFirst()
                    .orElseThrow(EventAuthorization::notFound);
            if (!event.getClan().getId().equals(locationClanId)) {
                throw EventAuthorization.notFound();
            }
        }
    }

    public EventReferences resolve(
            Long clanId, EventValues values, Long previousMemberId, boolean shareable) {
        FamilyMember member = null;
        if (values.relatedMemberId() != null) {
            member = members.findById(values.relatedMemberId()).orElseThrow(EventException::invalidReference);
            if (!clanId.equals(member.getFamilyTree().getClan().getId())
                    || member.isErasurePending() || member.isDirectIdentifiersRemoved()
                    || !Objects.equals(previousMemberId, member.getId())
                    && (member.isArchived() || member.getMergedInto() != null)) {
                throw EventException.invalidReference();
            }
            if (shareable && (member.getVisibility() != GenealogyVisibility.MEMBERS_ONLY
                    || member.isArchived() && member.getImportedToTreeId() == null
                    || member.getMergedInto() != null)) {
                throw EventException.referenceNotShareable();
            }
        }
        Location location = null;
        if (values.locationId() != null) {
            // A database row lock keeps deletion/visibility changes from invalidating this write.
            location = em.createQuery("select l from Location l where l.id = :id and l.clan.id = :clanId", Location.class)
                    .setParameter("id", values.locationId()).setParameter("clanId", clanId)
                    .setLockMode(LockModeType.PESSIMISTIC_READ).getResultStream().findFirst()
                    .orElseThrow(EventException::invalidReference);
            if (shareable && location.getVisibility() != LocationVisibility.PUBLIC
                    && location.getVisibility() != LocationVisibility.MEMBERS_ONLY) {
                throw EventException.referenceNotShareable();
            }
        }
        return new EventReferences(member, location);
    }
}
