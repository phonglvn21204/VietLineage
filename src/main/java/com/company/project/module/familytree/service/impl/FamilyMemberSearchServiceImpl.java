package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.module.familytree.dto.request.MemberSearchRequest;
import com.company.project.module.familytree.dto.response.MemberSearchPage;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.service.FamilyGraphService;
import com.company.project.module.familytree.service.FamilyMemberSearchService;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.familytree.support.MemberGraphFilter;
import com.company.project.module.familytree.support.VietnameseNameNormalizer;
import com.company.project.module.familytree.validator.MemberSearchQueryValidator;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class FamilyMemberSearchServiceImpl implements FamilyMemberSearchService {
    private final FamilyTreeAuthorization authorization;
    private final FamilyMemberRepository members;
    private final FamilyGraphService graphs;
    private final MemberGraphFilter filter;

    @Override
    public MemberSearchPage search(Long treeId, MemberSearchRequest request) {
        var tree = authorization.readTree(treeId);
        boolean owner = authorization.isOwner(tree.getClan());
        if (request.isIncludeArchived() && !owner) {
            throw new AccessDeniedException("Archived profiles require the owner");
        }
        request.setTreeId(treeId);
        MemberSearchQueryValidator.validatePaging(request);
        if (!request.getQ().isBlank()) {
            request.setQ(VietnameseNameNormalizer.display(request.getQ()));
        } else {
            request.setQ("");
        }
        MemberSearchQueryValidator.validateQuery(request);
        MemberSearchQueryValidator.validateGraphFilters(request);
        if (!filter.requested(request)) {
            return MemberSearchPage.from(
                    members.searchMembers(request, owner, null), false, null, Map.of());
        }
        var required = new HashSet<Long>();
        if (request.getReferenceMemberId() != null) {
            required.add(request.getReferenceMemberId());
        }
        if (request.getRootMemberId() != null) {
            required.add(request.getRootMemberId());
        }
        var graph = graphs.snapshot(treeId, request.isIncludeArchived(), required);
        var result = filter.apply(graph, request);
        var page = members.searchMembers(request, owner, result.ids());
        var distances = new LinkedHashMap<Long, List<Integer>>();
        for (var member : page) {
            if (result.distances().containsKey(member.id())) {
                distances.put(member.id(), result.distances().get(member.id()));
            }
        }
        return MemberSearchPage.from(page, result.limited(), graph.version(), distances);
    }
}
