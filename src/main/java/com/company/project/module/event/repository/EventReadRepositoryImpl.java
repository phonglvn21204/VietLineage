package com.company.project.module.event.repository;

import com.company.project.module.event.dto.request.EventListRequest;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.location.entity.Location;
import com.company.project.module.location.enums.LocationVisibility;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** ACL predicates are shared by content, count and detail; no filtering after paging. */
@RequiredArgsConstructor
public class EventReadRepositoryImpl implements EventReadRepository {
    private final EntityManager em;

    @Override
    public Page<Event> findVisible(Long clanId, boolean owner, EventListRequest request) {
        return findVisible(clanId, owner, request, List.of(0L), List.of(0L));
    }

    @Override
    public Page<Event> findVisible(Long clanId, boolean owner, EventListRequest request,
            List<Long> readableBranches, List<Long> managedBranches) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Event> query = cb.createQuery(Event.class);
        Root<Event> root = query.from(Event.class);
        query.select(root).where(filtered(cb, root, clanId, owner, request, readableBranches, managedBranches))
                .orderBy(
                        cb.asc(cb.<Integer>selectCase().when(cb.isNull(root.get("startTime")), 1).otherwise(0)),
                        cb.asc(root.get("startTime")), cb.asc(root.get("id")));
        List<Event> content = em.createQuery(query)
                .setFirstResult(request.page() * request.size())
                .setMaxResults(request.size()).getResultList();
        CriteriaQuery<Long> count = cb.createQuery(Long.class);
        Root<Event> countRoot = count.from(Event.class);
        count.select(cb.count(countRoot)).where(filtered(cb, countRoot, clanId, owner, request, readableBranches, managedBranches));
        long total = em.createQuery(count).getSingleResult();
        return new PageImpl<>(content, PageRequest.of(request.page(), request.size()), total);
    }

    @Override
    public Optional<Event> findVisibleById(Long clanId, Long eventId, boolean owner) {
        return findVisibleById(clanId, eventId, owner, List.of(0L), List.of(0L));
    }

    @Override
    public Optional<Event> findVisibleById(Long clanId, Long eventId, boolean owner,
            List<Long> readableBranches, List<Long> managedBranches) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Event> query = cb.createQuery(Event.class);
        Root<Event> root = query.from(Event.class);
        query.select(root).where(visible(cb, root, clanId, owner, readableBranches, managedBranches), cb.equal(root.get("id"), eventId));
        return em.createQuery(query).getResultStream().findFirst();
    }

    private Predicate filtered(
            CriteriaBuilder cb, Root<Event> root, Long clanId, boolean owner, EventListRequest request,
            List<Long> readableBranches, List<Long> managedBranches) {
        List<Predicate> terms = new ArrayList<>();
        terms.add(visible(cb, root, clanId, owner, readableBranches, managedBranches));
        if (request.branchId() != null) {
            terms.add(cb.equal(root.get("branch").get("id"), request.branchId()));
        }
        if (request.type() != null) {
            terms.add(cb.equal(root.get("type"), request.type()));
        }
        if (request.status() != null) {
            terms.add(cb.equal(root.get("status"), request.status()));
        }
        if (request.from() != null) {
            terms.add(cb.or(
                    cb.and(cb.isNotNull(root.get("endTime")),
                            cb.lessThan(root.<LocalDateTime>get("startTime"), request.to()),
                            cb.greaterThan(root.<LocalDateTime>get("endTime"), request.from())),
                    cb.and(cb.isNull(root.get("endTime")),
                            cb.greaterThanOrEqualTo(root.<LocalDateTime>get("startTime"), request.from()),
                            cb.lessThan(root.<LocalDateTime>get("startTime"), request.to()))));
        }
        return cb.and(terms.toArray(Predicate[]::new));
    }

    private Predicate visible(CriteriaBuilder cb, Root<Event> root, Long clanId, boolean owner,
            List<Long> readableBranches, List<Long> managedBranches) {
        Join<Event, FamilyMember> member = root.join("relatedMember", JoinType.LEFT);
        Join<Event, Location> location = root.join("location", JoinType.LEFT);
        Predicate memberAllowed = cb.and(
                cb.equal(member.join("familyTree", JoinType.LEFT)
                        .join("clan", JoinType.LEFT).get("id"), clanId),
                cb.isFalse(member.get("erasurePending")),
                cb.isFalse(member.get("directIdentifiersRemoved")));
        Predicate locationAllowed = cb.equal(location.join("clan", JoinType.LEFT).get("id"), clanId);
        Predicate statusAllowed = cb.conjunction();
        if (!owner) {
            statusAllowed = cb.and(
                    cb.or(cb.isNull(root.get("branch")), root.get("branch").get("id").in(readableBranches)),
                    cb.or(root.get("status").in(EventStatus.PUBLISHED, EventStatus.CANCELLED),
                            root.get("branch").get("id").in(managedBranches)));
            memberAllowed = cb.and(memberAllowed,
                    cb.equal(member.get("visibility"), GenealogyVisibility.MEMBERS_ONLY),
                    cb.or(cb.isFalse(member.get("archived")), cb.isNotNull(member.get("importedToTreeId"))),
                    cb.isNull(member.get("mergedInto")));
            locationAllowed = cb.and(locationAllowed,
                    location.get("visibility").in(LocationVisibility.PUBLIC, LocationVisibility.MEMBERS_ONLY));
        }
        return cb.and(cb.equal(root.get("clan").get("id"), clanId), statusAllowed,
                cb.or(cb.isNull(member.get("id")), memberAllowed),
                cb.or(cb.isNull(location.get("id")), locationAllowed));
    }
}
