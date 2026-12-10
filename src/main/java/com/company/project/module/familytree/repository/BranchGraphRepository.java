package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.enums.BranchExpansionKind;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Bounded, authorized reads. No full-tree snapshot or count query on the interactive path. */
@Repository
@RequiredArgsConstructor
public class BranchGraphRepository {
    private final EntityManager em;

    public List<FamilyMember> members(long treeId, boolean owner, Collection<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        var cb = em.getCriteriaBuilder();
        var q = cb.createQuery(FamilyMember.class);
        var m = q.from(FamilyMember.class);
        q.select(m).where(visibleMember(cb, m, treeId, owner), m.get("id").in(ids));
        q.orderBy(cb.asc(m.get("id")));
        return em.createQuery(q).setMaxResults(ids.size()).getResultList();
    }

    public List<FamilyMember> roots(long treeId, boolean owner, long afterId, int limit) {
        var cb = em.getCriteriaBuilder();
        var q = cb.createQuery(FamilyMember.class);
        var m = q.from(FamilyMember.class);
        var incoming = q.subquery(Long.class);
        var edge = incoming.from(FamilyRelationship.class);
        incoming.select(edge.get("id")).where(visibleEdge(cb, edge, treeId, owner),
                cb.equal(edge.get("relationshipType"), RelationshipType.PARENT_CHILD),
                cb.equal(edge.get("toMember").get("id"), m.get("id")));
        q.select(m).where(visibleMember(cb, m, treeId, owner), cb.gt(m.get("id"), afterId),
                cb.not(cb.exists(incoming))).orderBy(cb.asc(m.get("id")));
        return em.createQuery(q).setMaxResults(limit).getResultList();
    }

    public List<FamilyRelationship> adjacent(long treeId, boolean owner, Collection<Long> ids,
            BranchExpansionKind kind, long afterId, int limit) {
        if (ids.isEmpty()) {
            return List.of();
        }
        var cb = em.getCriteriaBuilder();
        var q = cb.createQuery(FamilyRelationship.class);
        var e = q.from(FamilyRelationship.class);
        e.fetch("fromMember");
        e.fetch("toMember");
        Predicate endpoints = e.get("fromMember").get("id").in(ids);
        if (kind == BranchExpansionKind.PARTNERS) {
            endpoints = cb.or(endpoints, e.get("toMember").get("id").in(ids));
        }
        q.select(e).where(visibleEdge(cb, e, treeId, owner), kind(cb, e, kind), endpoints,
                cb.gt(e.get("id"), afterId)).orderBy(cb.asc(e.get("id")));
        return em.createQuery(q).setMaxResults(limit).getResultList();
    }

    public List<FamilyRelationship> internal(long treeId, boolean owner, Collection<Long> ids,
            Collection<Long> loadedEdges, int limit) {
        if (ids.isEmpty()) {
            return List.of();
        }
        var cb = em.getCriteriaBuilder();
        var q = cb.createQuery(FamilyRelationship.class);
        var e = q.from(FamilyRelationship.class);
        e.fetch("fromMember");
        e.fetch("toMember");
        q.select(e).where(visibleEdge(cb, e, treeId, owner), e.get("fromMember").get("id").in(ids),
                e.get("toMember").get("id").in(ids),
                loadedEdges.isEmpty() ? cb.conjunction() : cb.not(e.get("id").in(loadedEdges)))
                .orderBy(cb.asc(e.get("id")));
        return em.createQuery(q).setMaxResults(limit).getResultList();
    }

    /** First missing edge per visible node, including missing edges whose endpoints are already loaded. */
    public Map<Long, Long> continuations(long treeId, boolean owner, Collection<Long> ids,
            Collection<Long> loadedEdges, BranchExpansionKind kind) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        var cb = em.getCriteriaBuilder();
        var q = cb.createTupleQuery();
        var m = q.from(FamilyMember.class);
        var missing = q.subquery(Long.class);
        var e = missing.from(FamilyRelationship.class);
        Predicate endpoints = cb.equal(e.get("fromMember").get("id"), m.get("id"));
        if (kind == BranchExpansionKind.PARTNERS) {
            endpoints = cb.or(endpoints, cb.equal(e.get("toMember").get("id"), m.get("id")));
        }
        missing.select(cb.min(e.<Long>get("id"))).where(visibleEdge(cb, e, treeId, owner),
                kind(cb, e, kind), endpoints,
                loadedEdges.isEmpty() ? cb.conjunction() : cb.not(e.get("id").in(loadedEdges)));
        q.multiselect(m.get("id"), missing).where(visibleMember(cb, m, treeId, owner), m.get("id").in(ids));
        Map<Long, Long> result = new LinkedHashMap<>();
        for (Tuple row : em.createQuery(q).setMaxResults(ids.size()).getResultList()) {
            Long firstMissing = row.get(1, Long.class);
            if (firstMissing != null) {
                result.put(row.get(0, Long.class), firstMissing - 1);
            }
        }
        return result;
    }

    private Predicate kind(CriteriaBuilder cb, Path<?> e, BranchExpansionKind kind) {
        return kind == BranchExpansionKind.CHILDREN
                ? cb.equal(e.get("relationshipType"), RelationshipType.PARENT_CHILD)
                : e.get("relationshipType").in(RelationshipType.SPOUSE, RelationshipType.PARTNER);
    }

    private Predicate visibleMember(CriteriaBuilder cb, Path<?> m, long treeId, boolean owner) {
        return cb.and(cb.equal(m.get("familyTree").get("id"), treeId), cb.isFalse(m.get("archived")),
                cb.isNull(m.get("mergedInto")), cb.isFalse(m.get("erasurePending")),
                cb.isFalse(m.get("directIdentifiersRemoved")), owner ? cb.conjunction()
                        : cb.equal(m.get("visibility"), GenealogyVisibility.MEMBERS_ONLY));
    }

    private Predicate visibleEdge(CriteriaBuilder cb, Path<?> e, long treeId, boolean owner) {
        return cb.and(cb.equal(e.get("familyTree").get("id"), treeId),
                cb.equal(e.get("status"), RelationshipStatus.ACCEPTED),
                visibleMember(cb, e.get("fromMember"), treeId, owner),
                visibleMember(cb, e.get("toMember"), treeId, owner), owner ? cb.conjunction()
                        : cb.equal(e.get("visibility"), GenealogyVisibility.MEMBERS_ONLY));
    }
}
