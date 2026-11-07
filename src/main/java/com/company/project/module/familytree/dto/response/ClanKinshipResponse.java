package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipVocabulary;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Clan-scoped result; path tree versions are not a version of the entire clan. */
public record ClanKinshipResponse(
        Long clanId,
        Long settingsTreeId,
        Long fromMemberId,
        Long toMemberId,
        String mode,
        LocalDate asOf,
        String status,
        String message,
        String ruleSetVersion,
        KinshipVocabulary kinshipVocabulary,
        KinshipJuniorAddress kinshipJuniorAddress,
        List<KinshipResponse.Relation> relations,
        List<FamilyGraphResponse.Node> pathNodes,
        List<FamilyGraphResponse.Edge> pathEdges,
        Map<Long, Long> memberTreeIds,
        Map<Long, TreeSource> pathTrees,
        boolean limitReached,
        Long linkedClanId) {
    public ClanKinshipResponse {
        relations = List.copyOf(relations);
        pathNodes = List.copyOf(pathNodes);
        pathEdges = List.copyOf(pathEdges);
        memberTreeIds = Map.copyOf(memberTreeIds);
        pathTrees = Map.copyOf(pathTrees);
    }

    public ClanKinshipResponse(
            Long clanId,
            Long settingsTreeId,
            Long fromMemberId,
            Long toMemberId,
            String mode,
            LocalDate asOf,
            String status,
            String message,
            String ruleSetVersion,
            KinshipVocabulary kinshipVocabulary,
            KinshipJuniorAddress kinshipJuniorAddress,
            List<KinshipResponse.Relation> relations,
            List<FamilyGraphResponse.Node> pathNodes,
            List<FamilyGraphResponse.Edge> pathEdges,
            Map<Long, Long> memberTreeIds,
            Map<Long, TreeSource> pathTrees,
            boolean limitReached) {
        this(
                clanId,
                settingsTreeId,
                fromMemberId,
                toMemberId,
                mode,
                asOf,
                status,
                message,
                ruleSetVersion,
                kinshipVocabulary,
                kinshipJuniorAddress,
                relations,
                pathNodes,
                pathEdges,
                memberTreeIds,
                pathTrees,
                limitReached,
                null);
    }

    public record TreeSource(String name, long version) {}
}
