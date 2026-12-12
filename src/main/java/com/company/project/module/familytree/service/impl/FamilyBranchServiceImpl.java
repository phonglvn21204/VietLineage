package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.exception.BadRequestException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.dto.request.BranchRequest;
import com.company.project.module.familytree.dto.response.BranchGraphResponse;
import com.company.project.module.familytree.dto.response.FamilyBranchResponse;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.BranchStatus;
import com.company.project.module.familytree.enums.BranchExpansionKind;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.mapper.FamilyBranchMapper;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.repository.FamilyBranchRepository;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.service.FamilyBranchService;
import com.company.project.module.familytree.service.FamilyGraphService;
import com.company.project.module.familytree.support.BranchGraphReader;
import com.company.project.module.familytree.support.BranchAccess;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import jakarta.persistence.criteria.JoinType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class FamilyBranchServiceImpl implements FamilyBranchService {
    private static final int BRANCH_LIMIT = 1000;
    private final FamilyBranchRepository branches;
    private final FamilyMemberRepository members;
    private final FamilyTreeAuthorization authorization;
    private final ClanAuthorization caller;
    private final FamilyGraphService graphs;
    private final FamilyBranchMapper mapper;
    private final BranchGraphReader graphReader;
    private final BranchAccess branchAccess;
    private final AuditLogService audit;

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public FamilyBranchResponse management(Long treeId, Long branchId, long expectedVersion, boolean enabled) {
        caller.caller();
        FamilyTree tree = authorization.lockTreeForWrite(treeId);
        FamilyBranch branch = find(treeId, branchId);
        if (expectedVersion != branch.getVersion()) {
            conflict("VERSION_CONFLICT");
        }
        if (enabled && (branch.getHeadUser() == null || branch.getStatus() != BranchStatus.ACTIVE
                || branch.getRootMember() == null || !readable(branch))) {
            conflict("BRANCH_MANAGEMENT_UNAVAILABLE");
        }
        branch.setManagementEnabled(enabled);
        if (enabled && !branchAccess.canManage(branch, branch.getHeadUser().getId())) {
            conflict("BRANCH_MANAGEMENT_UNAVAILABLE");
        }
        branch.setLeadershipVersion(branch.getLeadershipVersion() + 1);
        branch.setUpdatedAt(LocalDateTime.now());
        branches.flush();
        touchAndAudit(tree, branch, "BRANCH_MANAGEMENT_CHANGE");
        return response(branch, true);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public FamilyBranchResponse create(Long treeId, BranchRequest request) {
        caller.caller();
        FamilyTree tree = authorization.lockTreeForWrite(treeId);
        List<FamilyBranch> existing = all(treeId);
        if (existing.size() >= BRANCH_LIMIT) {
            conflict("BRANCH_LIMIT_REACHED");
        }
        FamilyBranch branch = new FamilyBranch();
        branch.setTree(tree);
        apply(branch, request, existing, snapshot(treeId));
        branches.saveAndFlush(branch);
        touchAndAudit(tree, branch, "BRANCH_CREATE");
        return response(branch, true);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public FamilyBranchResponse patch(Long treeId, Long branchId, BranchRequest request) {
        caller.caller();
        FamilyTree tree = authorization.lockTreeForWrite(treeId);
        FamilyBranch branch = find(treeId, branchId);
        if (branch.getRootMember()!=null) {
            branch.getRootMember().requireEditableGenealogy();
        }
        if (!Objects.equals(request.expectedVersion(), branch.getVersion())) {
            conflict("VERSION_CONFLICT");
        }
        apply(branch, request, all(treeId), snapshot(treeId));
        branch.setUpdatedAt(LocalDateTime.now());
        branches.flush();
        touchAndAudit(tree, branch, "BRANCH_UPDATE");
        return response(branch, true);
    }

    private void apply(FamilyBranch branch, BranchRequest request, List<FamilyBranch> existing,
            FamilyGraphSnapshot source) {
        if (source.limitReached()) {
            conflict("BRANCH_GRAPH_LIMIT_REACHED");
        }
        FamilyMember root = branch.getRootMember();
        if (request.has("rootMemberId")) {
            root = request.rootMemberId() == null ? null
                    : members.findByIdAndFamilyTreeId(request.rootMemberId(), branch.getTree().getId())
                    .filter(FamilyBranchServiceImpl::available)
                    .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", request.rootMemberId()));
        }
        FamilyBranch parent = branch.getParentBranch();
        if (request.has("parentBranchId")) {
            parent = request.parentBranchId() == null ? null : find(branch.getTree().getId(), request.parentBranchId());
        }
        BranchStatus status = request.has("status") ? request.status() : branch.getStatus();
        validateHierarchy(branch, parent, root, status, existing, source);
        if (request.has("name")) {
            branch.setName(request.name());
        }
        if (request.has("description")) {
            branch.setDescription(request.description());
        }
        if (!Objects.equals(branch.getRootMember(), root) || branch.getStatus() != status) {
            branch.setManagementEnabled(false);
        }
        branch.setRootMember(root);
        branch.setParentBranch(parent);
        branch.setStatus(status);
    }

    private void validateHierarchy(FamilyBranch candidate, FamilyBranch parent, FamilyMember root,
            BranchStatus status, List<FamilyBranch> existing, FamilyGraphSnapshot source) {
        record State(Long parent, Long root, BranchStatus status) {}
        Map<Long, State> states = new HashMap<>();
        for (FamilyBranch branch : existing) {
            states.put(branch.getId(), new State(branch.getParentBranch() == null ? null : branch.getParentBranch().getId(),
                    branch.getRootMember() == null ? null : branch.getRootMember().getId(), branch.getStatus()));
            if (!Objects.equals(branch.getId(), candidate.getId()) && root != null && branch.getRootMember() != null
                    && root.getId().equals(branch.getRootMember().getId())) {
                conflict("BRANCH_ROOT_ALREADY_USED");
            }
        }
        Long key = candidate.getId() == null ? 0L : candidate.getId();
        states.put(key, new State(parent == null ? null : parent.getId(), root == null ? null : root.getId(), status));
        for (Long id : states.keySet()) {
            Set<Long> visited = new HashSet<>();
            Long next = id;
            while (next != null) {
                if (!visited.add(next)) {
                    conflict("BRANCH_CYCLE");
                }
                next = states.get(next).parent();
            }
        }
        Map<Long, List<Long>> children = new HashMap<>();
        source.edges().stream().filter(FamilyGraphSnapshot.Edge::isParent).forEach(edge ->
                children.computeIfAbsent(edge.fromMemberId(), unused -> new ArrayList<>()).add(edge.toMemberId()));
        for (State child : states.values()) {
            if (child.parent() == null) {
                continue;
            }
            State ancestor = states.get(child.parent());
            if (child.status() == BranchStatus.ACTIVE && ancestor.status() == BranchStatus.ARCHIVED) {
                conflict("BRANCH_PARENT_ARCHIVED");
            }
            if (ancestor.root() != null && child.root() != null
                    && !descendant(ancestor.root(), child.root(), children)) {
                conflict("BRANCH_ROOT_NOT_DESCENDANT");
            }
        }
    }

    private boolean descendant(Long root, Long target, Map<Long, List<Long>> children) {
        Set<Long> visited = new HashSet<>();
        ArrayDeque<Long> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            Long id = queue.remove();
            if (!visited.add(id)) {
                continue;
            }
            for (Long child : children.getOrDefault(id, List.of())) {
                if (child.equals(target)) {
                    return true;
                }
                queue.add(child);
            }
        }
        return false;
    }

    @Override
    public FamilyBranchResponse get(Long treeId, Long branchId) {
        caller.caller();
        FamilyTree tree = authorization.readTree(treeId);
        FamilyBranch branch = find(treeId, branchId);
        boolean owner = authorization.isOwner(tree.getClan());
        if (!owner && !readable(branch)) {
            throw new ResourceNotFoundException("FamilyBranch", branchId);
        }
        return response(branch, owner);
    }

    @Override
    public PageResponse<FamilyBranchResponse> list(Long treeId, BranchStatus status, Long parentId, Pageable pageable) {
        caller.caller();
        FamilyTree tree = authorization.readTree(treeId);
        boolean owner = authorization.isOwner(tree.getClan());
        if (parentId != null && !owner && !readable(find(treeId, parentId))) {
            throw new ResourceNotFoundException("FamilyBranch", parentId);
        }
        Specification<FamilyBranch> scope = (r, q, cb) -> {
            var root = r.join("rootMember", JoinType.LEFT);
            var filter = cb.equal(r.get("tree").get("id"), treeId);
            if (status != null) {
                filter = cb.and(filter, cb.equal(r.get("status"), status));
            }
            if (parentId != null) {
                filter = cb.and(filter, cb.equal(r.get("parentBranch").get("id"), parentId));
            }
            if (!owner) {
                filter = cb.and(filter, cb.or(cb.isNull(r.get("rootMember")), cb.and(
                        cb.equal(root.get("visibility"), GenealogyVisibility.MEMBERS_ONLY),
                        cb.isFalse(root.get("archived")), cb.isNull(root.get("mergedInto")),
                        cb.isFalse(root.get("erasurePending")), cb.isFalse(root.get("directIdentifiersRemoved")))));
            }
            return filter;
        };
        return PageResponse.from(branches.findAll(scope, pageable).map(branch -> response(branch, owner)));
    }

    @Override
    public BranchGraphResponse graph(Long treeId, Long branchId, Long focusId, int depth, int maxNodes, int maxEdges,
            Long expectedVersion, long afterRootId) {
        caller.caller();
        FamilyTree tree = authorization.readTree(treeId);
        if (afterRootId > 0 && (expectedVersion == null || focusId != null || branchId != null)) {
            throw new BadRequestException("Root continuation requires expectedVersion and no focus or branch");
        }
        checkVersion(tree, expectedVersion);
        FamilyBranch expanded = branchId == null ? null : find(treeId, branchId);
        if (expanded != null) {
            if (!authorization.isOwner(expanded.getTree().getClan()) && !readable(expanded)) {
                throw new ResourceNotFoundException("FamilyBranch", branchId);
            }
            if (expanded.getStatus() != BranchStatus.ACTIVE || expanded.getRootMember() == null) {
                conflict("BRANCH_NOT_EXPANDABLE");
            }
            focusId = expanded.getRootMember().getId();
        }
        return graphReader.graph(tree, authorization.isOwner(tree.getClan()), all(treeId), expanded,
                focusId, depth, maxNodes, maxEdges, afterRootId);
    }

    @Override
    public BranchGraphResponse expandMember(Long treeId, Long memberId, BranchExpansionKind kind,
            long expectedVersion, long afterRelationshipId, int limit) {
        caller.caller();
        FamilyTree tree = authorization.readTree(treeId);
        checkVersion(tree, expectedVersion);
        return graphReader.expand(tree, authorization.isOwner(tree.getClan()), all(treeId),
                memberId, kind, afterRelationshipId, limit);
    }

    private void checkVersion(FamilyTree tree, Long expectedVersion) {
        if (expectedVersion != null && tree.getVersion() != expectedVersion) {
            conflict("VERSION_CONFLICT");
        }
    }

    private FamilyGraphSnapshot snapshot(Long treeId) {
        return snapshot(treeId, Set.of());
    }

    private FamilyGraphSnapshot snapshot(Long treeId, Set<Long> requiredIds) {
        FamilyGraphSnapshot loaded = graphs.snapshot(treeId, false, requiredIds);
        Set<Long> usable = new HashSet<>();
        members.findAllById(loaded.nodes().keySet()).stream().filter(FamilyBranchServiceImpl::available)
                .forEach(member -> usable.add(member.getId()));
        Map<Long, FamilyGraphSnapshot.Node> nodes = new LinkedHashMap<>();
        loaded.nodes().forEach((id, node) -> {
            if (usable.contains(id)) {
                nodes.put(id, node);
            }
        });
        return new FamilyGraphSnapshot(loaded.treeId(), loaded.version(), loaded.policy(), loaded.vocabulary(),
                loaded.juniorAddress(), loaded.termOverrides(), nodes,
                loaded.edges().stream().filter(edge -> usable.contains(edge.fromMemberId())
                        && usable.contains(edge.toMemberId())).toList(), List.of(), loaded.limitReached());
    }

    private List<FamilyBranch> all(Long treeId) {
        var page = branches.findByTreeId(treeId, PageRequest.of(0, BRANCH_LIMIT + 1, Sort.by("id")));
        if (page.getTotalElements() > BRANCH_LIMIT) {
            conflict("BRANCH_LIMIT_REACHED");
        }
        return page.getContent();
    }

    private FamilyBranch find(Long treeId, Long id) {
        return branches.findByIdAndTreeId(id, treeId).orElseThrow(() -> new ResourceNotFoundException("FamilyBranch", id));
    }

    private FamilyBranchResponse response(FamilyBranch branch, boolean owner) {
        FamilyMember root = branch.getRootMember();
        Long rootId = root != null && available(root)
                && (owner || root.getVisibility() == GenealogyVisibility.MEMBERS_ONLY) ? root.getId() : null;
        FamilyBranch parent = branch.getParentBranch();
        return mapper.response(branch, rootId, parent != null && (owner || readable(parent)) ? parent.getId() : null);
    }

    private boolean readable(FamilyBranch branch) {
        FamilyMember root = branch.getRootMember();
        return root == null || available(root) && root.getVisibility() == GenealogyVisibility.MEMBERS_ONLY;
    }

    private static boolean available(FamilyMember member) {
        return !member.isArchived() && member.getMergedInto() == null && !member.isErasurePending()
                && !member.isDirectIdentifiersRemoved();
    }

    private void touchAndAudit(FamilyTree tree, FamilyBranch branch, String action) {
        tree.setUpdatedAt(LocalDateTime.now());
        branches.flush();
        audit.append(new AuditEntry(caller.callerId(), action, "FAMILY_BRANCH", branch.getId(),
                Map.of("treeId", tree.getId(), "version", branch.getVersion())));
    }

    private static void conflict(String code) {
        throw new GenealogyException(code, "Branch operation conflicts with the current genealogy", HttpStatus.CONFLICT);
    }
}
