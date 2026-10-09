package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.dto.response.FamilyGraphResponse.Node;
import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipVocabulary;

import lombok.Builder;

import java.time.LocalDate;
import java.util.List;

public record KinshipResponse(
        Long treeId,
        long graphVersion,
        Long fromMemberId,
        Long toMemberId,
        String mode,
        LocalDate asOf,
        String status,
        String message,
        String ruleSetVersion,
        KinshipVocabulary kinshipVocabulary,
        KinshipJuniorAddress kinshipJuniorAddress,
        List<Relation> relations,
        List<Node> pathNodes,
        boolean limitReached) {
    public KinshipResponse {
        relations = List.copyOf(relations);
        pathNodes = List.copyOf(pathNodes);
    }

    /** fromCallsTo means how FROM refers to TO; toCallsFrom is the reverse. */
    @Builder(toBuilder = true)
    public record Relation(
            String type,
            String basis,
            String fromCallsTo,
            String toCallsFrom,
            String fromToDescription,
            String toFromDescription,
            Integer fromUp,
            Integer toUp,
            Integer cousinDegree,
            Integer removed,
            List<Long> commonAncestorIds,
            List<Path> paths,
            String fromSide,
            String toSide,
            List<String> missingFacts,
            boolean explanationsTruncated,
            String temporalState) {
        public Relation {
            commonAncestorIds =
                    commonAncestorIds == null ? List.of() : List.copyOf(commonAncestorIds);
            paths = paths == null ? List.of() : List.copyOf(paths);
            missingFacts = missingFacts == null ? List.of() : List.copyOf(missingFacts);
        }
    }

    public record Path(
            Long commonAncestorId,
            List<Long> fromMembers,
            List<Long> toMembers,
            List<Long> edgeIds,
            String temporalState) {
        public Path {
            fromMembers = List.copyOf(fromMembers);
            toMembers = List.copyOf(toMembers);
            edgeIds = List.copyOf(edgeIds);
            temporalState = temporalState == null ? "NOT_APPLICABLE" : temporalState;
        }
    }
}
