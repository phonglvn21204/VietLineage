package com.company.project.module.familytree.support;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.MemberName;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.model.DuplicateDetectionSnapshot;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.MemberNameRepository;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class DuplicateDetectionReader {
    public static final int MEMBER_LIMIT = 10_000;
    private final FamilyMemberRepository members;
    private final MemberNameRepository names;
    private final FamilyRelationshipRepository relationships;
    private final MemberDuplicateMatcher matcher;

    public FamilyMember requireEligible(Long treeId, Long id) {
        return members.findOne((r, q, cb) -> cb.and(eligible(r, cb, treeId), cb.equal(r.get("id"), id)))
                .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", id));
    }

    public DuplicateDetectionSnapshot read(FamilyTree tree) {
        Long treeId = tree.getId();
        Specification<FamilyMember> scope = (r, q, cb) -> eligible(r, cb, treeId);
        var people = members.findAll(scope, PageRequest.of(0, MEMBER_LIMIT, Sort.by("id")));
        complete(people.getTotalElements(), MEMBER_LIMIT);
        Specification<MemberName> aliasScope = (r, q, cb) -> eligible(r.get("member"), cb, treeId);
        var aliases = names.findAll(aliasScope, PageRequest.of(0, 20_000, Sort.by("id")));
        complete(aliases.getTotalElements(), 20_000);
        Specification<FamilyRelationship> edgeScope = (r, q, cb) -> cb.and(
                cb.equal(r.get("familyTree").get("id"), treeId),
                cb.equal(r.get("status"), RelationshipStatus.ACCEPTED),
                eligible(r.get("fromMember"), cb, treeId), eligible(r.get("toMember"), cb, treeId));
        var edges = relationships.findAll(edgeScope, PageRequest.of(0, 40_000, Sort.by("id")));
        complete(edges.getTotalElements(), 40_000);
        Map<Long, Set<String>> aliasValues = new HashMap<>();
        for (var name : aliases) {
            aliasValues.computeIfAbsent(name.getMember().getId(), k -> new HashSet<>())
                    .add(VietnameseNameNormalizer.search(name.getValue()));
        }
        Map<Long, Set<MemberDuplicateMatcher.Parent>> parents = new HashMap<>();
        Map<Long, Set<Long>> partners = new HashMap<>();
        Set<DuplicateDetectionSnapshot.Pair> direct = new HashSet<>();
        for (var edge : edges) {
            Long from = edge.getFromMember().getId(), to = edge.getToMember().getId();
            direct.add(DuplicateDetectionSnapshot.Pair.of(from, to));
            if (edge.getRelationshipType() == RelationshipType.PARENT_CHILD
                    && edge.getParentageKind() != null && edge.getParentRole() != null) {
                parents.computeIfAbsent(to, k -> new HashSet<>()).add(
                        new MemberDuplicateMatcher.Parent(from, edge.getParentageKind(), edge.getParentRole()));
            } else if (edge.getRelationshipType() == RelationshipType.SPOUSE
                    || edge.getRelationshipType() == RelationshipType.PARTNER) {
                partners.computeIfAbsent(from, k -> new HashSet<>()).add(to);
                partners.computeIfAbsent(to, k -> new HashSet<>()).add(from);
            }
        }
        Map<Long, FamilyMember> byId = new HashMap<>();
        Map<Long, MemberDuplicateMatcher.Profile> profiles = new HashMap<>();
        for (var member : people) {
            Long id = member.getId();
            byId.put(id, member);
            profiles.put(id, MemberDuplicateMatcher.Profile.from(member, aliasValues.getOrDefault(id, Set.of()),
                    parents.getOrDefault(id, Set.of()), partners.getOrDefault(id, Set.of())));
        }
        return new DuplicateDetectionSnapshot(tree, Map.copyOf(byId), Map.copyOf(profiles), Set.copyOf(direct),
                digest(tree, people.getContent(), aliases.getContent(), edges.getContent()));
    }

    public Optional<MemberDuplicateMatcher.Match> match(DuplicateDetectionSnapshot snapshot, long a, long b) {
        return matcher.match(snapshot.profiles().get(a), snapshot.profiles().get(b),
                snapshot.directlyRelated().contains(DuplicateDetectionSnapshot.Pair.of(a, b)));
    }

    public static Predicate eligible(Path<FamilyMember> member, CriteriaBuilder cb, Long treeId) {
        return cb.and(cb.equal(member.get("familyTree").get("id"), treeId),
                cb.isFalse(member.get("archived")), cb.isNull(member.get("mergedInto")),
                cb.isFalse(member.get("erasurePending")), cb.isFalse(member.get("directIdentifiersRemoved")),
                cb.isFalse(member.get("unknownName")));
    }

    public static void complete(long count, int maximum) {
        if (count > maximum) {
            throw new GenealogyException("DUPLICATE_SCAN_LIMIT_REACHED",
                    "Duplicate detection requires a smaller tree or an offline review", HttpStatus.CONFLICT);
        }
    }

    private byte[] digest(FamilyTree tree, List<FamilyMember> people,
            List<MemberName> aliases, List<FamilyRelationship> edges) {
        // Length-prefixed metadata only. Names, dates and free text never enter this vector.
        try {
            var bytes = new ByteArrayOutputStream();
            try (var out = new DataOutputStream(bytes)) {
                out.writeUTF("DUP_REVIEW_CONTEXT_V1");
                out.writeUTF(DuplicateDetectionSnapshot.METHOD);
                out.writeLong(tree.getId());
                out.writeLong(tree.getVersion());
                out.writeLong(tree.getClan().getOwner() == null ? 0 : tree.getClan().getOwner().getId());
                out.writeInt(people.size());
                for (var m : people.stream().sorted(Comparator.comparing(FamilyMember::getId)).toList()) {
                    out.writeLong(m.getId());
                    out.writeLong(m.getVersion());
                }
                out.writeInt(aliases.size());
                for (var n : aliases.stream().sorted(Comparator.comparing(MemberName::getId)).toList()) {
                    out.writeLong(n.getId());
                    out.writeLong(n.getMember().getId());
                }
                out.writeInt(edges.size());
                for (var e : edges.stream().sorted(Comparator.comparing(FamilyRelationship::getId)).toList()) {
                    out.writeLong(e.getId());
                    out.writeLong(e.getVersion());
                    out.writeLong(e.getFromMember().getId());
                    out.writeLong(e.getToMember().getId());
                    out.writeUTF(String.valueOf(e.getRelationshipType()));
                    out.writeUTF(String.valueOf(e.getParentageKind()));
                    out.writeUTF(String.valueOf(e.getParentRole()));
                }
            }
            return MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray());
        } catch (IOException | NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Unable to build duplicate context");
        }
    }
}

