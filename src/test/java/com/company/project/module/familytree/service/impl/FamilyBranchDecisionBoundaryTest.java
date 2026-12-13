package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.dto.request.BranchRequest;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.BranchStatus;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.mapper.FamilyBranchMapper;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Node;
import com.company.project.module.familytree.repository.FamilyBranchRepository;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.service.FamilyGraphService;
import com.company.project.module.familytree.support.BranchGraphReader;
import com.company.project.module.familytree.support.BranchAccess;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Decision tests complement HTTP/SQL paging and transaction tests in FamilyBranchIntegrationTest. */
class FamilyBranchDecisionBoundaryTest {
    private final FamilyBranchRepository branches = mock(FamilyBranchRepository.class);
    private final FamilyMemberRepository members = mock(FamilyMemberRepository.class);
    private final FamilyTreeAuthorization auth = mock(FamilyTreeAuthorization.class);
    private final ClanAuthorization caller = mock(ClanAuthorization.class);
    private final FamilyGraphService graphs = mock(FamilyGraphService.class);
    private final BranchGraphReader reader = mock(BranchGraphReader.class);
    private final BranchAccess branchAccess = mock(BranchAccess.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final FamilyBranchServiceImpl service = new FamilyBranchServiceImpl(branches, members, auth, caller,
            graphs, new FamilyBranchMapper(), reader, branchAccess, audit);
    private final FamilyTree tree = FamilyTree.builder().id(10L).clan(Clan.builder().id(20L).build()).build();
    private FamilyMember child;
    private FamilyMember ancestor;
    private FamilyBranch branch;
    private FamilyBranch parent;
    private FamilyGraphSnapshot snapshot;

    @BeforeEach
    void setup() {
        child = person(1);
        ancestor = person(2);
        branch = branch(30, child);
        parent = branch(50, ancestor);
        snapshot = new FamilyGraphSnapshot(10L, 0, KinshipPolicy.PARENT_ORDER,
                Map.of(1L, Node.from(child), 2L, Node.from(ancestor)), List.of(), List.of(), false);
        when(auth.readTree(10L)).thenReturn(tree);
        when(auth.lockTreeForWrite(10L)).thenReturn(tree);
        when(caller.callerId()).thenReturn(1L);
        when(branches.findByIdAndTreeId(30L, 10L)).thenReturn(Optional.of(branch));
        when(branches.findByIdAndTreeId(50L, 10L)).thenReturn(Optional.of(parent));
        when(branches.findByTreeId(eq(10L), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(branch, parent)));
        when(members.findByIdAndFamilyTreeId(1L, 10L)).thenReturn(Optional.of(child));
        when(members.findAllById(any())).thenReturn(List.of(child, ancestor));
        when(graphs.snapshot(eq(10L), eq(false), any())).thenAnswer(call -> snapshot);
    }

    @ParameterizedTest
    @ValueSource(strings = {"archived", "merged", "erasure", "removed"})
    void aMemberCannotReadABranchWhoseRootIsNoLongerAvailable(String defect) {
        hide(child, defect);
        assertThatThrownBy(() -> service.get(10L, 30L)).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {"restricted", "archived", "merged", "erasure", "removed"})
    void readableChildrenDoNotDiscloseAnUnavailableParentsIdentifier(String defect) {
        branch.setParentBranch(parent);
        hide(ancestor, defect);
        var result = service.get(10L, 30L);
        assertThat(result.rootMemberId()).isEqualTo(1L);
        assertThat(result.parentBranchId()).isNull();
        assertThat(branch.getParentBranch()).isSameAs(parent);
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {"restricted", "archived", "merged", "erasure", "removed", "null-root"})
    void ownersRetainBranchMetadataButUnavailableRootsAreRedacted(String defect) {
        when(auth.isOwner(tree.getClan())).thenReturn(true);
        if (defect.equals("null-root")) {
            branch.setRootMember(null);
        } else {
            hide(child, defect);
        }
        var result = service.get(10L, 30L);
        assertThat(result.id()).isEqualTo(30L);
        assertThat(result.name()).isEqualTo("Synthetic branch 30");
        assertThat(result.rootMemberId()).isEqualTo(defect.equals("restricted") ? 1L : null);
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {"archived", "merged", "erasure", "removed"})
    void creatingABranchCannotUseAnUnavailableRoot(String defect) {
        hide(child, defect);
        assertThatThrownBy(() -> service.create(10L, new BranchRequest("Synthetic", null, 1L, null,
                BranchStatus.ACTIVE, null, Set.of("name", "rootMemberId"))))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(branches, never()).saveAndFlush(any());
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void incompleteGenealogyCannotAuthorizeCreatingOrChangingTheBranchHierarchy(boolean create) {
        snapshot = new FamilyGraphSnapshot(10L, 0, KinshipPolicy.PARENT_ORDER,
                snapshot.nodes(), List.of(), List.of(), true);
        var request = new BranchRequest("Replacement", null, null, null, null, 0L, Set.of("name"));
        conflict("BRANCH_GRAPH_LIMIT_REACHED", () -> {
            if (create) {
                service.create(10L, request);
            } else {
                service.patch(10L, 30L, request);
            }
        });
        assertThat(branch.getName()).isEqualTo("Synthetic branch 30");
        verify(branches, never()).saveAndFlush(any());
        verify(branches, never()).flush();
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {"archived", "merged", "erasure", "removed", "available"})
    void anUnavailableIntermediatePersonCannotProveBranchDescent(String defect) {
        var bridge = person(3);
        if (!defect.equals("available")) {
            hide(bridge, defect);
        }
        snapshot = new FamilyGraphSnapshot(10L, 0, KinshipPolicy.PARENT_ORDER,
                Map.of(1L, Node.from(child), 2L, Node.from(ancestor), 3L, Node.from(bridge)),
                List.of(edge(60, 2, 3), edge(61, 3, 1)), List.of(), false);
        when(members.findAllById(any())).thenReturn(List.of(child, ancestor, bridge));
        var request = new BranchRequest(null, null, null, 50L, null, 0L, Set.of("parentBranchId"));
        if (defect.equals("available")) {
            assertThat(service.patch(10L, 30L, request).parentBranchId()).isEqualTo(50L);
            assertThat(branch.getParentBranch()).isSameAs(parent);
            verifyBranchUpdate();
        } else {
            conflict("BRANCH_ROOT_NOT_DESCENDANT", () -> service.patch(10L, 30L, request));
            assertThat(branch.getParentBranch()).isNull();
            assertThat(branch.getRootMember()).isSameAs(child);
            verify(branches, never()).flush();
            verifyNoInteractions(audit);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"focus", "branch"})
    void rootContinuationCannotBeCombinedWithAnotherGraphScope(String scope) {
        Long branchId = scope.equals("branch") ? 30L : null;
        Long focusId = scope.equals("focus") ? 1L : null;
        assertThatThrownBy(() -> service.graph(10L, branchId, focusId, 3, 100, 100, 0L, 1))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(reader);
        verify(branches, never()).findByTreeId(eq(10L), any(Pageable.class));
    }

    @Test
    void explicitlyClearingTheRootPreservesBranchMetadataAndAuditsTheChange() {
        var result = service.patch(10L, 30L,
                new BranchRequest(null, null, null, null, null, 0L, Set.of("rootMemberId")));
        assertThat(result.rootMemberId()).isNull();
        assertThat(result.name()).isEqualTo("Synthetic branch 30");
        assertThat(result.status()).isEqualTo(BranchStatus.ACTIVE);
        assertThat(branch.getRootMember()).isNull();
        verifyBranchUpdate();
    }

    @Test
    void explicitlyClearingTheParentKeepsTheChildsOwnRoot() {
        branch.setParentBranch(parent);
        var result = service.patch(10L, 30L,
                new BranchRequest(null, null, null, null, null, 0L, Set.of("parentBranchId")));
        assertThat(result.parentBranchId()).isNull();
        assertThat(result.rootMemberId()).isEqualTo(1L);
        assertThat(branch.getParentBranch()).isNull();
        verifyBranchUpdate();
    }

    @Test
    void rootlessBranchesCanChangeMetadataWithoutInventingAnAnchor() {
        branch.setRootMember(null);
        var result = service.patch(10L, 30L,
                new BranchRequest("Reviewed metadata", null, null, null, null, 0L, Set.of("name")));
        assertThat(result.name()).isEqualTo("Reviewed metadata");
        assertThat(result.rootMemberId()).isNull();
        verifyBranchUpdate();
    }

    @ParameterizedTest
    @ValueSource(strings = {"parent", "child"})
    void metadataHierarchyDoesNotInventDescentWhenEitherBranchHasNoRoot(String rootless) {
        if (rootless.equals("parent")) {
            parent.setRootMember(null);
        } else {
            branch.setRootMember(null);
        }
        var result = service.patch(10L, 30L,
                new BranchRequest(null, null, null, 50L, null, 0L, Set.of("parentBranchId")));
        assertThat(result.parentBranchId()).isEqualTo(50L);
        assertThat(result.rootMemberId()).isEqualTo(rootless.equals("child") ? null : 1L);
        verifyBranchUpdate();
    }

    @ParameterizedTest
    @ValueSource(ints = {999, 1000, 1001})
    void branchCreationEnforcesTheInventoryLimitBeforeLoadingTheGraph(int existingCount) {
        List<FamilyBranch> existing = LongStream.range(100, 100L + existingCount)
                .mapToObj(id -> branch(id, null)).toList();
        when(branches.findByTreeId(eq(10L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(existing, PageRequest.of(0, 1001), existingCount));
        var request = new BranchRequest("Last permitted branch", null, null, null,
                BranchStatus.ACTIVE, null, Set.of("name"));
        if (existingCount == 999) {
            doAnswer(call -> {
                FamilyBranch created = call.getArgument(0);
                created.setId(2000L);
                return created;
            }).when(branches).saveAndFlush(any());
            var result = service.create(10L, request);
            assertThat(result.id()).isEqualTo(2000L);
            assertThat(result.name()).isEqualTo("Last permitted branch");
            assertThat(result.rootMemberId()).isNull();
            verify(audit).append(new AuditEntry(1L, "BRANCH_CREATE", "FAMILY_BRANCH", 2000L,
                    Map.of("treeId", 10L, "version", 0L)));
        } else {
            conflict("BRANCH_LIMIT_REACHED", () -> service.create(10L, request));
            verifyNoInteractions(graphs, audit);
            verify(branches, never()).saveAndFlush(any());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"restricted", "archived", "merged", "erasure", "removed"})
    void filteringByAnUnreadableParentCannotExposeItsChildren(String defect) {
        hide(ancestor, defect);
        assertThatThrownBy(() -> service.list(10L, BranchStatus.ACTIVE, 50L, PageRequest.of(0, 20)))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(branches, never()).findAll(any(Specification.class), any(Pageable.class));
        verifyNoInteractions(audit);
    }

    @Test
    void convergingAncestorPathsDoNotProveDescentToAnUnrelatedRoot() {
        var left = person(3);
        var right = person(4);
        var shared = person(5);
        snapshot = new FamilyGraphSnapshot(10L, 0, KinshipPolicy.PARENT_ORDER,
                Map.of(1L, Node.from(child), 2L, Node.from(ancestor), 3L, Node.from(left),
                        4L, Node.from(right), 5L, Node.from(shared)),
                List.of(edge(60, 2, 3), edge(61, 2, 4), edge(62, 3, 5), edge(63, 4, 5)), List.of(), false);
        when(members.findAllById(any())).thenReturn(List.of(child, ancestor, left, right, shared));
        conflict("BRANCH_ROOT_NOT_DESCENDANT", () -> service.patch(10L, 30L,
                new BranchRequest(null, null, null, 50L, null, 0L, Set.of("parentBranchId"))));
        assertThat(branch.getParentBranch()).isNull();
        verifyNoInteractions(audit);
        verify(branches, never()).flush();
    }

    private FamilyMember person(long id) {
        return FamilyMember.builder().id(id).familyTree(tree).fullName("Synthetic " + id).gender(Gender.UNKNOWN)
                .lifeStatus(LifeStatus.UNKNOWN).visibility(GenealogyVisibility.MEMBERS_ONLY).build();
    }

    private FamilyBranch branch(long id, FamilyMember root) {
        var result = new FamilyBranch();
        result.setId(id);
        result.setTree(tree);
        result.setName("Synthetic branch " + id);
        result.setRootMember(root);
        return result;
    }

    private Edge edge(long id, long from, long to) {
        return new Edge(id, 0, from, to, RelationshipType.PARENT_CHILD, ParentageKind.BIOLOGICAL,
                ParentRole.FATHER, null, null, null, null, null);
    }

    private void hide(FamilyMember person, String defect) {
        switch (defect) {
            case "restricted" -> person.setVisibility(GenealogyVisibility.RESTRICTED);
            case "archived" -> person.setArchived(true);
            case "merged" -> person.setMergedInto(FamilyMember.builder().id(99L).build());
            case "erasure" -> person.setErasurePending(true);
            case "removed" -> person.setDirectIdentifiersRemoved(true);
            default -> throw new IllegalArgumentException(defect);
        }
    }

    private void verifyBranchUpdate() {
        verify(audit).append(new AuditEntry(1L, "BRANCH_UPDATE", "FAMILY_BRANCH", 30L,
                Map.of("treeId", 10L, "version", 0L)));
    }

    private void conflict(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(GenealogyException.class)
                .satisfies(error -> assertThat(((GenealogyException) error).getErrorCode()).isEqualTo(code));
    }
}
