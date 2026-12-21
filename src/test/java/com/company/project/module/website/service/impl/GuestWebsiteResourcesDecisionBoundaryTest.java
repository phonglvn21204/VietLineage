package com.company.project.module.website.service.impl;

import com.company.project.module.profileshare.support.GuestProfileToken;

import com.company.project.common.exception.BusinessException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.GraphDirection;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.mapper.FamilyGraphMapper;
import com.company.project.module.media.repository.MediaAlbumRepository;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.service.WebsiteSharingService;
import com.company.project.module.website.support.WebsiteAuthorization;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Real graph mapping with mocked bounded query results; this is not SQL paging or native-lock evidence. */
@ExtendWith(MockitoExtension.class)
class GuestWebsiteResourcesDecisionBoundaryTest {
    @Mock private WebsiteSharingService sharing;
    @Mock private ClanWebsiteRepository websites;
    @Mock private MediaAlbumRepository albums;
    @Mock private MediaAssetRepository assets;
    @Mock private StorageService storage;
    @Mock private EntityManager em;
    @Mock(answer = Answers.RETURNS_SELF) private TypedQuery<FamilyMember> memberQuery;
    @Mock(answer = Answers.RETURNS_SELF) private TypedQuery<FamilyRelationship> relationshipQuery;
    private GuestWebsiteResourcesService service;
    private ClanWebsite website;
    private FamilyTree tree;

    @BeforeEach
    void fixture() {
        Clan clan = Clan.builder().id(1L).build();
        website = ClanWebsite.builder().id(10L).clan(clan).slug("guest-site").build();
        tree = FamilyTree.builder().id(31L).clan(clan).name("Selected family tree").version(27L).build();
        service = new GuestWebsiteResourcesService(sharing, websites, albums, assets, storage, em,
                Mappers.getMapper(FamilyGraphMapper.class),
                new GuestProfileToken(
                        "test-secret-with-at-least-thirty-two-characters"));
    }

    @ParameterizedTest
    @CsvSource({"0,0,false,0,0", "1000,0,false,1000,0", "1001,0,true,1000,0",
            "1000,4000,false,1000,4000", "1000,4001,true,1000,4000", "1001,4001,true,1000,4000"})
    void guestGraphReportsTruncationOnlyAfterTheNodeOrEdgeBudgetIsExceeded(
            int nodeCount, int edgeCount, boolean limited, int returnedNodes, int returnedEdges) {
        allow("{\"guestTreeIds\":[31]}");
        when(em.find(FamilyTree.class, 31L)).thenReturn(tree);
        List<FamilyMember> members = LongStream.rangeClosed(1, nodeCount)
                .mapToObj(id -> FamilyMember.builder().id(id).familyTree(tree).fullName("Visible " + id).build()).toList();
        when(em.createQuery(anyString(), eq(FamilyMember.class))).thenReturn(memberQuery);
        when(memberQuery.getResultList()).thenReturn(members);
        List<FamilyRelationship> edges = edges(members.subList(0, Math.min(nodeCount, 1000)), edgeCount);
        if (nodeCount > 0) {
            when(em.createQuery(anyString(), eq(FamilyRelationship.class))).thenReturn(relationshipQuery);
            when(relationshipQuery.getResultList()).thenReturn(edges);
        }

        var graph = service.treeGraph("guest-site", "grant", 31L);

        assertThat(graph.treeId()).isEqualTo(31L);
        assertThat(graph.version()).isEqualTo(27L);
        assertThat(graph.direction()).isEqualTo(GraphDirection.FAMILY);
        assertThat(graph.nodes()).extracting(node -> node.id())
                .containsExactlyElementsOf(LongStream.rangeClosed(1, returnedNodes).boxed().toList());
        assertThat(graph.nodes()).allSatisfy(node -> assertThat(node.fullName()).isEqualTo("Visible " + node.id()));
        assertThat(graph.edges()).hasSize(returnedEdges);
        assertThat(graph.edges()).extracting(edge -> edge.id())
                .containsExactlyElementsOf(LongStream.rangeClosed(1, returnedEdges).boxed().toList());
        Set<Long> returnedIds = graph.nodes().stream().map(node -> node.id()).collect(Collectors.toSet());
        assertThat(graph.edges()).allSatisfy(edge -> {
            assertThat(returnedIds).contains(edge.fromMemberId(), edge.toMemberId());
            assertThat(edge.type()).isEqualTo(RelationshipType.SIBLING);
        });
        assertThat(graph.limitReached()).isEqualTo(limited);
        assertThat(graph.hasMore()).isEqualTo(limited);
        assertThat(graph.completeness()).isEqualTo(limited ? "LIMIT_REACHED" : "SCOPE_COMPLETE");
        verify(memberQuery).setMaxResults(1001);
        if (nodeCount == 0) {
            verify(em, never()).createQuery(anyString(), eq(FamilyRelationship.class));
        } else {
            verify(relationshipQuery).setMaxResults(4001);
            verify(relationshipQuery).setParameter("ids", returnedIds);
            verify(relationshipQuery).setParameter("status", RelationshipStatus.ACCEPTED);
            verify(relationshipQuery).setParameter("visibility", GenealogyVisibility.MEMBERS_ONLY);
        }
        verifyNoInteractions(storage, albums, assets);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"{}", "{\"guestTreeIds\":null}", "{\"guestTreeIds\":{\"id\":31}}", "{\"guestTreeIds\":[]}"})
    void absentOrNonArrayLegacySelectionDoesNotImplicitlyShareAnyTree(String selection) {
        allow(selection);
        assertThat(service.trees("guest-site", null)).isEmpty();
        verifyNoInteractions(em, albums, assets, storage);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "{\"guestTreeIds\":[}"})
    void corruptStoredSelectionIsNotFoundInsteadOfOpeningTheClan(String selection) {
        allow(selection);
        notFound(() -> service.trees("guest-site", null));
        verifyNoInteractions(em, albums, assets, storage);
    }

    @Test
    void legacyMixedSelectionAcceptsOnlyPositiveIntegerIdsAndStillChecksTheirClan() {
        allow("{\"guestTreeIds\":[null,true,\"31\",1.5,0,-7,31,32,33]}");
        when(em.find(FamilyTree.class, 31L)).thenReturn(tree);
        when(em.find(FamilyTree.class, 32L)).thenReturn(FamilyTree.builder().id(32L)
                .clan(Clan.builder().id(2L).build()).name("Foreign secret tree").build());
        when(em.find(FamilyTree.class, 33L)).thenReturn(null);

        var result = service.trees("guest-site", null);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).id()).isEqualTo(31L);
        assertThat(result.get(0).name()).isEqualTo("Selected family tree");
        verify(em, never()).find(FamilyTree.class, 1L);
        verify(em, never()).find(FamilyTree.class, 0L);
        verify(em, never()).find(FamilyTree.class, -7L);
        verifyNoInteractions(albums, assets, storage);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "foreign"})
    void retainedTreeSelectionCannotOpenDeletedOrForeignTree(String reason) {
        allow("{\"guestTreeIds\":[31]}");
        FamilyTree result = reason.equals("missing") ? null : FamilyTree.builder().id(31L)
                .clan(Clan.builder().id(2L).build()).name("Foreign secret tree").build();
        when(em.find(FamilyTree.class, 31L)).thenReturn(result);
        notFound(() -> service.treeGraph("guest-site", null, 31L));
        verify(em, never()).createQuery(anyString(), eq(FamilyMember.class));
        verifyNoInteractions(albums, assets, storage);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 10001})
    void outOfRangeAlbumPageCannotReachResourceOrFileLookup(int page) {
        notFound(() -> service.album("guest-site", "grant", 41L, page));
        verifyNoInteractions(sharing, websites, albums, assets, storage, em);
    }

    @ParameterizedTest
    @ValueSource(strings = {"events", "albums", "album", "trees", "graph", "member"})
    void revokedWebsiteAccessStopsEveryGuestResourceBeforeAnyResourceLookup(String route) {
        when(sharing.site("guest-site", "revoked-grant")).thenThrow(WebsiteAuthorization.notFound());
        notFound(() -> {
            switch (route) {
                case "events" -> service.events("guest-site", "revoked-grant");
                case "albums" -> service.albums("guest-site", "revoked-grant");
                case "album" -> service.album("guest-site", "revoked-grant", 41L, 0);
                case "trees" -> service.trees("guest-site", "revoked-grant");
                case "graph" -> service.treeGraph("guest-site", "revoked-grant", 31L);
                case "member" -> service.treeMember("guest-site", "revoked-grant", 31L, 51L);
                default -> throw new IllegalArgumentException(route);
            }
        });
        verifyNoInteractions(websites, albums, assets, storage, em);
    }

    private void allow(String selection) {
        website.setSelectionJson(selection);
        when(websites.findBySlug("guest-site")).thenReturn(Optional.of(website));
    }

    private List<FamilyRelationship> edges(List<FamilyMember> members, int count) {
        List<FamilyRelationship> result = new ArrayList<>();
        for (int from = 0; from < members.size() && result.size() < count; from++) {
            for (int to = from + 1; to < members.size() && result.size() < count; to++) {
                result.add(FamilyRelationship.builder().id((long) result.size() + 1).familyTree(tree)
                        .fromMember(members.get(from)).toMember(members.get(to))
                        .relationshipType(RelationshipType.SIBLING).status(RelationshipStatus.ACCEPTED)
                        .visibility(GenealogyVisibility.MEMBERS_ONLY).build());
            }
        }
        assertThat(result).hasSize(count);
        return result;
    }

    private void notFound(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class, error -> {
            assertThat(error.getErrorCode()).isEqualTo("RESOURCE_NOT_FOUND");
            assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(error.getMessage()).isEqualTo("Website resource not found");
        });
    }
}
