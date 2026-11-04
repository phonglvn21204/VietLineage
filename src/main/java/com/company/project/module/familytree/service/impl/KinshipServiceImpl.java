package com.company.project.module.familytree.service.impl;

import com.company.project.module.familytree.dto.response.ClanKinshipResponse;
import com.company.project.module.familytree.dto.response.KinshipResponse;
import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipMode;
import com.company.project.module.familytree.enums.KinshipVocabulary;
import com.company.project.module.familytree.mapper.FamilyGraphMapper;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.service.FamilyGraphService;
import com.company.project.module.familytree.service.KinshipService;
import com.company.project.module.familytree.support.kinship.BloodKinshipCalculator;
import com.company.project.module.familytree.support.kinship.FamilyKinshipCalculator;
import com.company.project.module.familytree.support.kinship.VietnameseKinshipResolver;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class KinshipServiceImpl implements KinshipService {
    private final FamilyGraphService graphs;
    private final FamilyMemberRepository members;
    private final BloodKinshipCalculator blood;
    private final FamilyKinshipCalculator family;
    private final VietnameseKinshipResolver labels;
    private final FamilyGraphMapper mapper;

    @Override
    public KinshipResponse kinship(
            Long treeId,
            Long from,
            Long to,
            int maxDepth,
            int maxPaths,
            boolean includeArchived,
            KinshipMode mode,
            LocalDate asOf,
            KinshipVocabulary vocabulary,
            KinshipJuniorAddress juniorAddress) {
        var stored = graphs.snapshot(treeId, includeArchived, Set.copyOf(List.of(from, to)));
        return calculate(stored, from, to, maxDepth, maxPaths, mode, asOf, vocabulary, juniorAddress);
    }

    @Override
    public ClanKinshipResponse kinshipInClan(
            Long clanId, Long settingsTreeId, Long from, Long to, int maxDepth, int maxPaths,
            boolean includeArchived, KinshipMode mode, LocalDate asOf,
            KinshipVocabulary vocabulary, KinshipJuniorAddress juniorAddress) {
        return kinshipInClan(
                clanId,
                settingsTreeId,
                from,
                to,
                null,
                maxDepth,
                maxPaths,
                includeArchived,
                mode,
                asOf,
                vocabulary,
                juniorAddress);
    }

    @Override
    public ClanKinshipResponse kinshipInClan(
            Long clanId, Long settingsTreeId, Long from, Long to, Long linkedClanId, int maxDepth, int maxPaths,
            boolean includeArchived, KinshipMode mode, LocalDate asOf,
            KinshipVocabulary vocabulary, KinshipJuniorAddress juniorAddress) {
        var graph = linkedClanId != null
                ? graphs.crossClanSnapshot(clanId, linkedClanId, settingsTreeId, includeArchived, Set.copyOf(List.of(from, to)))
                : graphs.clanSnapshot(clanId, settingsTreeId, includeArchived, Set.copyOf(List.of(from, to)));
        var result = calculate(graph, from, to, maxDepth, maxPaths, mode, asOf, vocabulary, juniorAddress);
        var pathEdgeIds = new LinkedHashSet<Long>();
        result.relations().forEach(relation -> relation.paths().forEach(path -> pathEdgeIds.addAll(path.edgeIds())));
        var pathEdges = graph.edges().stream().filter(edge -> pathEdgeIds.contains(edge.id()))
                .map(mapper::toEdge).toList();
        var memberTrees = new LinkedHashMap<Long, Long>();
        var pathTrees = new LinkedHashMap<Long, ClanKinshipResponse.TreeSource>();
        var ids = result.pathNodes().stream().map(node -> node.id()).toList();
        for (var origin : members.findOriginsByIds(ids)) {
            memberTrees.put(origin.getMemberId(), origin.getTreeId());
            pathTrees.put(origin.getTreeId(), new ClanKinshipResponse.TreeSource(
                    origin.getTreeName(), origin.getTreeVersion()));
        }
        return new ClanKinshipResponse(clanId, settingsTreeId, from, to, result.mode(), result.asOf(),
                result.status(), result.message(), result.ruleSetVersion(), result.kinshipVocabulary(),
                result.kinshipJuniorAddress(), result.relations(), result.pathNodes(), pathEdges, memberTrees,
                pathTrees, result.limitReached(), linkedClanId);
    }

    private KinshipResponse calculate(
            FamilyGraphSnapshot stored, Long from, Long to, int maxDepth, int maxPaths,
            KinshipMode mode, LocalDate asOf, KinshipVocabulary vocabulary,
            KinshipJuniorAddress juniorAddress) {
        var graph =
                vocabulary == null && juniorAddress == null
                        ? stored
                        : new FamilyGraphSnapshot(
                                stored.treeId(),
                                stored.version(),
                                stored.policy(),
                                vocabulary == null ? stored.vocabulary() : vocabulary,
                                juniorAddress == null ? stored.juniorAddress() : juniorAddress,
                                stored.termOverrides(),
                                stored.nodes(),
                                stored.edges(),
                                stored.siblingOrders(),
                                stored.limitReached());
        var analysis = blood.calculate(graph, from, to, maxDepth, maxPaths);
        var relations = new ArrayList<>(analysis.relations());
        boolean limited = analysis.limited();
        if (mode == KinshipMode.FAMILY) {
            var additional = family.calculate(graph, from, to, asOf, maxDepth, maxPaths);
            relations.addAll(additional.relations());
            limited |= additional.limited();
        }
        if (relations.size() > 20) {
            relations = new ArrayList<>(relations.subList(0, 20));
            limited = true;
        }
        relations.replaceAll(r -> labels.resolve(graph, from, to, r));
        boolean orderConflict =
                relations.stream().anyMatch(r -> r.missingFacts().contains("ORDER_CONFLICT"));
        boolean temporalAmbiguous =
                analysis.relations().isEmpty()
                        && relations.stream()
                                .anyMatch(r -> "POSSIBLY_ACTIVE".equals(r.temporalState()))
                        && relations.stream()
                                .noneMatch(r -> "DEFINITELY_ACTIVE".equals(r.temporalState()));
        String status =
                limited
                        ? "SEARCH_LIMIT_REACHED"
                        : analysis.conflictingAssertion() || temporalAmbiguous || orderConflict
                                ? "AMBIGUOUS"
                                : relations.isEmpty() ? "UNDETERMINED" : "RESOLVED";
        String message =
                switch (status) {
                    case "SEARCH_LIMIT_REACHED" ->
                            "Đã chạm giới hạn tìm kiếm; kết quả có thể chưa đầy đủ.";
                    case "AMBIGUOUS" ->
                            "Có dữ kiện hoặc thời điểm chưa đủ chắc chắn; xem từng cơ sở quan hệ.";
                    case "UNDETERMINED" -> "Chưa xác định được từ dữ liệu được phép xem.";
                    default -> "Quan hệ dựa trên dữ liệu được phép xem.";
                };
        LinkedHashSet<Long> pathIds = new LinkedHashSet<>(List.of(from, to));
        for (var relation : relations) {
            for (var path : relation.paths()) {
                pathIds.addAll(path.fromMembers());
                pathIds.addAll(path.toMembers());
            }
        }
        return new KinshipResponse(
                graph.treeId(),
                graph.version(),
                from,
                to,
                mode.name(),
                asOf == null ? LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")) : asOf,
                status,
                message,
                labels.version(graph),
                graph.vocabulary(),
                graph.juniorAddress(),
                relations,
                pathIds.stream().map(graph.nodes()::get).map(mapper::toNode).toList(),
                limited);
    }
}
