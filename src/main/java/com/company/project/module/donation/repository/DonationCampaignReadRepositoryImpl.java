package com.company.project.module.donation.repository;

import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.enums.DonationCampaignStatus;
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

import java.util.List;
import java.util.Optional;

@RequiredArgsConstructor
public class DonationCampaignReadRepositoryImpl implements DonationCampaignReadRepository {
    private final EntityManager em;

    @Override
    public Page<DonationCampaign> findVisible(Long clanId, boolean owner, DonationListRequest request) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<DonationCampaign> query = cb.createQuery(DonationCampaign.class);
        Root<DonationCampaign> root = query.from(DonationCampaign.class);
        query.select(root).where(filtered(cb, root, clanId, owner, request))
                .orderBy(cb.desc(root.get("createdAt")), cb.desc(root.get("id")));
        List<DonationCampaign> content = em.createQuery(query).setFirstResult(request.page() * request.size())
                .setMaxResults(request.size()).getResultList();
        CriteriaQuery<Long> count = cb.createQuery(Long.class);
        Root<DonationCampaign> countRoot = count.from(DonationCampaign.class);
        count.select(cb.count(countRoot)).where(filtered(cb, countRoot, clanId, owner, request));
        return new PageImpl<>(content, PageRequest.of(request.page(), request.size()), em.createQuery(count).getSingleResult());
    }

    @Override
    public Optional<DonationCampaign> findVisibleById(Long clanId, Long id, boolean owner) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<DonationCampaign> query = cb.createQuery(DonationCampaign.class);
        Root<DonationCampaign> root = query.from(DonationCampaign.class);
        query.select(root).where(visible(cb, root, clanId, owner), cb.equal(root.get("id"), id));
        return em.createQuery(query).getResultStream().findFirst();
    }

    private Predicate filtered(CriteriaBuilder cb, Root<DonationCampaign> root,
            Long clanId, boolean owner, DonationListRequest request) {
        Predicate allowed = visible(cb, root, clanId, owner);
        return request.status() == null ? allowed : cb.and(allowed, cb.equal(root.get("status"), request.status()));
    }

    private Predicate visible(CriteriaBuilder cb, Root<DonationCampaign> root, Long clanId, boolean owner) {
        Join<DonationCampaign, Event> event = root.join("event", JoinType.LEFT);
        Join<Event, FamilyMember> member = event.join("relatedMember", JoinType.LEFT);
        Join<Event, Location> location = event.join("location", JoinType.LEFT);
        Predicate memberAllowed = cb.and(cb.equal(member.join("familyTree", JoinType.LEFT)
                .join("clan", JoinType.LEFT).get("id"), clanId), cb.isFalse(member.get("erasurePending")),
                cb.isFalse(member.get("directIdentifiersRemoved")));
        Predicate locationAllowed = cb.equal(location.join("clan", JoinType.LEFT).get("id"), clanId);
        Predicate statusAllowed = cb.conjunction();
        Predicate eventStatus = cb.conjunction();
        if (!owner) {
            statusAllowed = root.get("status").in(DonationCampaignStatus.OPEN,
                    DonationCampaignStatus.CLOSED, DonationCampaignStatus.CANCELLED);
            eventStatus = event.get("status").in(EventStatus.PUBLISHED, EventStatus.CANCELLED);
            memberAllowed = cb.and(memberAllowed, cb.equal(member.get("visibility"), GenealogyVisibility.MEMBERS_ONLY),
                    cb.isFalse(member.get("archived")), cb.isNull(member.get("mergedInto")));
            locationAllowed = cb.and(locationAllowed,
                    location.get("visibility").in(LocationVisibility.PUBLIC, LocationVisibility.MEMBERS_ONLY));
        }
        Predicate eventAllowed = cb.and(cb.equal(event.get("clan").get("id"), clanId), eventStatus,
                cb.or(cb.isNull(member.get("id")), memberAllowed),
                cb.or(cb.isNull(location.get("id")), locationAllowed));
        return cb.and(cb.equal(root.get("clan").get("id"), clanId), statusAllowed,
                cb.or(cb.isNull(event.get("id")), eventAllowed));
    }
}
