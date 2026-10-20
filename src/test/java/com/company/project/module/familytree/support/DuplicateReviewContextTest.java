package com.company.project.module.familytree.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.MemberName;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.model.DuplicateDetectionSnapshot;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.user.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

class DuplicateReviewContextTest {
    @Test
    void pairOrderIsCanonicalAndNeitherInputNorReturnedDigestCanMutateSnapshot() {
        byte[] bytes = new byte[]{1, 2, 3};
        var snapshot = new DuplicateDetectionSnapshot(null, Map.of(), Map.of(), Set.of(), bytes);
        String key = snapshot.key(11, 22);
        assertThat(key).matches("[0-9a-f]{64}").isEqualTo(snapshot.key(22, 11));
        assertThat(snapshot.key(11, 23)).isNotEqualTo(key);
        bytes[0] = 99;
        snapshot.digest()[0] = 98;
        assertThat(snapshot.key(11, 22)).isEqualTo(key);
    }

    @Test
    void canonicalVectorIgnoresInputOrderingAndRawPrivateFieldsButChangesWithVersions() {
        var members = mock(FamilyMemberRepository.class);
        var names = mock(MemberNameRepository.class);
        var edges = mock(FamilyRelationshipRepository.class);
        var tree = FamilyTree.builder().id(8L).clan(Clan.builder().id(9L)
                .owner(User.builder().id(7L).build()).build()).build();
        var a = FamilyMember.builder().id(11L).fullName("Synthetic first").build();
        var b = FamilyMember.builder().id(22L).fullName("Synthetic second").build();
        var alias = MemberName.builder().id(33L).member(a).value("Synthetic alias").build();
        var edge = FamilyRelationship.builder().id(44L).fromMember(a).toMember(b)
                .relationshipType(RelationshipType.PARTNER).build();
        when(members.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(a, b)), new PageImpl<>(List.of(b, a)));
        when(names.findAll(any(Specification.class), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(alias)));
        when(edges.findAll(any(Specification.class), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(edge)));
        var reader = new DuplicateDetectionReader(members, names, edges, new MemberDuplicateMatcher());
        var key = reader.read(tree).key(11, 22);
        a.setFullName("Other raw private value");
        b.setDateOfBirth(LocalDate.of(1900, 1, 1));
        alias.setValue("Other private alias");
        edge.setSourceNote("Other private note");
        assertThat(reader.read(tree).key(22, 11)).isEqualTo(key);
        edge.setVersion(1);
        assertThat(reader.read(tree).key(11, 22)).isNotEqualTo(key);
    }
}
