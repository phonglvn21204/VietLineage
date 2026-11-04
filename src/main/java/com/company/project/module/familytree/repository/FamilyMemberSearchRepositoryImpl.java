package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.dto.request.MemberSearchRequest;
import com.company.project.module.familytree.dto.response.MemberSearchResponse;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.MemberName;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.support.VietnameseNameNormalizer;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.AbstractQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Criteria is the deliberate repository exception: bind values, scope ACL, rank and page in SQL.
 */
@RequiredArgsConstructor
public class FamilyMemberSearchRepositoryImpl implements FamilyMemberSearchRepository {
    private final EntityManager em;

    @Override
    public Page<MemberSearchResponse> searchMembers(
            MemberSearchRequest data, boolean owner, Set<Long> graphIds) {
        return search(data, owner, graphIds, null);
    }

    @Override
    public Page<MemberSearchResponse> searchMembersInClan(Long clanId, MemberSearchRequest data, boolean owner) {
        return search(data, owner, null, clanId);
    }

    private Page<MemberSearchResponse> search(MemberSearchRequest data, boolean owner, Set<Long> graphIds, Long clanId) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Tuple> query = cb.createTupleQuery();
        Root<FamilyMember> member = query.from(FamilyMember.class);
        String normalized = VietnameseNameNormalizer.search(data.getQ());
        String folded = data.getQ().toLowerCase(Locale.ROOT);
        Expression<Integer> rank =
                normalized.isEmpty()
                        ? cb.literal(4)
                        : cb.<Integer>selectCase()
                                .when(cb.equal(member.get("foldedName"), folded), 0)
                                .when(cb.equal(member.get("normalizedName"), normalized), 1)
                                .when(alias(cb, query, member, normalized, owner, true), 2)
                                .otherwise(3);
        query.multiselect(member, rank)
                .where(predicates(cb, query, member, data, owner, graphIds, clanId))
                .orderBy(cb.asc(rank), cb.asc(member.get("id")));
        List<Tuple> rows =
                em.createQuery(query)
                        .setFirstResult(Math.toIntExact((long) data.getPage() * data.getSize()))
                        .setMaxResults(data.getSize())
                        .getResultList();
        CriteriaQuery<Long> count = cb.createQuery(Long.class);
        Root<FamilyMember> root = count.from(FamilyMember.class);
        count.select(cb.count(root)).where(predicates(cb, count, root, data, owner, graphIds, clanId));
        long total = em.createQuery(count).getSingleResult();
        List<MemberSearchResponse> content =
                rows.stream()
                        .map(
                                row -> {
                                    FamilyMember m = row.get(0, FamilyMember.class);
                                    int r = row.get(1, Integer.class);
                                    Integer year =
                                            m.getBirthDate() != null
                                                    ? m.getBirthDate().getYear()
                                                    : m.getDateOfBirth() != null
                                                            ? m.getDateOfBirth().getYear()
                                                            : null;
                                    String reason =
                                            switch (r) {
                                                case 0 -> "FULL_NAME_EXACT";
                                                case 1 -> "NORMALIZED_NAME";
                                                case 2 -> "ALIAS";
                                                case 3 -> "TOKENS";
                                                default -> "LIST";
                                            };
                                    return new MemberSearchResponse(
                                            m.getId(),
                                            m.getFullName(),
                                            m.getGender(),
                                            year,
                                            m.getLifeStatus(),
                                            m.getHometown(),
                                            m.getAvatarUrl(),
                                            m.isArchived(),
                                            reason);
                                })
                        .toList();
        return new PageImpl<>(content, PageRequest.of(data.getPage(), data.getSize()), total);
    }

    private Predicate[] predicates(
            CriteriaBuilder cb,
            AbstractQuery<?> q,
            Root<FamilyMember> m,
            MemberSearchRequest d,
            boolean owner,
            Set<Long> graphIds, Long clanId) {
        List<Predicate> predicates = new ArrayList<>();
        if (clanId != null) {
            predicates.add(cb.equal(m.get("familyTree").get("clan").get("id"), clanId));
        }
        if (d.getTreeId() != null) {
            predicates.add(cb.equal(m.get("familyTree").get("id"), d.getTreeId()));
        }
        if (!owner) {
            predicates.add(cb.equal(m.get("visibility"), GenealogyVisibility.MEMBERS_ONLY));
        }
        if (!d.isIncludeArchived()) {
            predicates.add(cb.isFalse(m.get("archived")));
        }
        if (graphIds != null) {
            predicates.add(graphIds.isEmpty() ? cb.disjunction() : m.get("id").in(graphIds));
        }
        String normalized = VietnameseNameNormalizer.search(d.getQ());
        if (!normalized.isEmpty()) {
            List<Predicate> allTokens = new ArrayList<>();
            for (String token : normalized.split(" ")) {
                allTokens.add(cb.like(m.get("normalizedName"), "%" + escape(token) + "%", '\\'));
            }
            predicates.add(
                    cb.or(
                            cb.and(allTokens.toArray(Predicate[]::new)),
                            alias(cb, q, m, normalized, owner, false)));
        }
        if (d.getGender() != null) {
            predicates.add(cb.equal(m.get("gender"), d.getGender()));
        }
        if (d.getLifeStatus() != null) {
            predicates.add(cb.equal(m.get("lifeStatus"), d.getLifeStatus()));
        }
        if (d.getHometown() != null && !d.getHometown().isBlank()) {
            predicates.add(
                    cb.like(
                            m.get("normalizedHometown"),
                            "%" + escape(VietnameseNameNormalizer.search(d.getHometown())) + "%",
                            '\\'));
        }
        if (d.getBirthYearFrom() != null) {
            predicates.add(
                    cb.or(
                            cb.ge(m.get("birthDate").get("year"), d.getBirthYearFrom()),
                            cb.and(
                                    cb.isNull(m.get("birthDate").get("year")),
                                    cb.greaterThanOrEqualTo(
                                            m.get("dateOfBirth"),
                                            LocalDate.of(d.getBirthYearFrom(), 1, 1)))));
        }
        if (d.getBirthYearTo() != null) {
            predicates.add(
                    cb.or(
                            cb.le(m.get("birthDate").get("year"), d.getBirthYearTo()),
                            cb.and(
                                    cb.isNull(m.get("birthDate").get("year")),
                                    cb.lessThanOrEqualTo(
                                            m.get("dateOfBirth"),
                                            LocalDate.of(d.getBirthYearTo(), 12, 31)))));
        }
        return predicates.toArray(Predicate[]::new);
    }

    private Predicate alias(
            CriteriaBuilder cb,
            AbstractQuery<?> q,
            Root<FamilyMember> member,
            String normalized,
            boolean owner,
            boolean exact) {
        Subquery<Integer> exists = q.subquery(Integer.class);
        Root<MemberName> alias = exists.from(MemberName.class);
        List<Predicate> terms = new ArrayList<>();
        terms.add(cb.equal(alias.get("member").get("id"), member.get("id")));
        if (!owner) {
            terms.add(cb.equal(alias.get("visibility"), GenealogyVisibility.MEMBERS_ONLY));
        }
        if (exact) {
            terms.add(cb.equal(alias.get("normalizedValue"), normalized));
        } else {
            for (String token : normalized.split(" ")) {
                terms.add(cb.like(alias.get("normalizedValue"), "%" + escape(token) + "%", '\\'));
            }
        }
        exists.select(cb.literal(1)).where(terms.toArray(Predicate[]::new));
        return cb.exists(exists);
    }

    private String escape(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
