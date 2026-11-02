package com.company.project.module.familytree.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.service.FamilyGraphService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.util.Set;

@SpringBootTest
@AutoConfigureMockMvc
class ClanGraphSnapshotIntegrationTest extends GenealogyTestFixture {
    @Autowired private FamilyGraphService graphs;
    @Autowired private FamilyRelationshipRepository relationships;
    @MockBean private FamilyTreeAuthorization authorization;
    private FamilyTree first;
    private FamilyTree second;
    private FamilyMember a;
    private FamilyMember b;
    private FamilyMember foreign;

    @BeforeEach
    void setup() {
        var clan = newClan(newUser());
        first = newTree(clan);
        second = newTree(clan);
        a = newMember(first, "First tree");
        b = newMember(second, "Second tree");
        foreign = newMember(newTree(newClan(newUser())), "Other clan");
        when(authorization.readTree(first.getId())).thenReturn(first);
    }

    @Test
    void includesAllTreesOfClanWithoutInventingLinks() {
        var graph = graphs.clanSnapshot(first.getClan().getId(), first.getId(), false,
                Set.of(a.getId(), b.getId()));
        assertThat(graph.nodes()).containsOnlyKeys(a.getId(), b.getId());
        assertThat(graph.edges()).isEmpty();
        assertThat(graph.policy()).isEqualTo(first.getKinshipPolicy());
        assertThat(graph.vocabulary()).isEqualTo(first.getKinshipVocabulary());
        assertThat(graph.limitReached()).isFalse();
    }

    @Test
    void originalSnapshotRemainsLimitedToOneTree() {
        assertThat(graphs.snapshot(first.getId(), false, Set.of()).nodes())
                .containsOnlyKeys(a.getId());
        assertThatThrownBy(() -> graphs.snapshot(first.getId(), false, Set.of(b.getId())))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void rejectsRequiredEndpointOutsideClan() {
        assertThatThrownBy(() -> graphs.clanSnapshot(first.getClan().getId(), first.getId(), false,
                Set.of(a.getId(), foreign.getId())))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void rejectsSettingsTreeFromDifferentClan() {
        assertThatThrownBy(() -> graphs.clanSnapshot(foreign.getFamilyTree().getClan().getId(),
                first.getId(), false, Set.of(a.getId())))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void keepsReadAuthorizationAtEntryPoint() {
        when(authorization.readTree(first.getId()))
                .thenThrow(new ResourceNotFoundException("FamilyTree", first.getId()));
        assertThatThrownBy(() -> graphs.clanSnapshot(first.getClan().getId(), first.getId(), false,
                Set.of(a.getId())))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void filtersHiddenEndpointsAndTheirEdgesBeforeTraversal() {
        var child = newMember(second, "Visible child");
        relationships.saveAndFlush(FamilyRelationship.builder().familyTree(second)
                .fromMember(b).toMember(child).relationshipType(RelationshipType.PARENT_CHILD)
                .parentageKind(ParentageKind.BIOLOGICAL).parentRole(ParentRole.FATHER)
                .status(RelationshipStatus.ACCEPTED).sourceNote("fixture")
                .canonicalKey("PARENT_CHILD:" + b.getId() + ":" + child.getId() + ":BIOLOGICAL")
                .build());
        assertThat(graphs.clanSnapshot(first.getClan().getId(), first.getId(), false, Set.of()).edges())
                .hasSize(1);
        b.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(b);
        var graph = graphs.clanSnapshot(first.getClan().getId(), first.getId(), false, Set.of());
        assertThat(graph.nodes()).containsOnlyKeys(a.getId(), child.getId());
        assertThat(graph.edges()).isEmpty();
        assertThatThrownBy(() -> graphs.clanSnapshot(first.getClan().getId(), first.getId(), false,
                Set.of(b.getId()))).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void archivedProfilesStillRequireOwner() {
        b.setArchived(true);
        members.saveAndFlush(b);
        assertThat(graphs.clanSnapshot(first.getClan().getId(), first.getId(), false, Set.of()).nodes())
                .containsOnlyKeys(a.getId());
        assertThatThrownBy(() -> graphs.clanSnapshot(first.getClan().getId(), first.getId(), true,
                Set.of())).isInstanceOf(AccessDeniedException.class);
        when(authorization.isOwner(first.getClan())).thenReturn(true);
        assertThat(graphs.clanSnapshot(first.getClan().getId(), first.getId(), true, Set.of()).nodes())
                .containsOnlyKeys(a.getId(), b.getId());
    }
}
