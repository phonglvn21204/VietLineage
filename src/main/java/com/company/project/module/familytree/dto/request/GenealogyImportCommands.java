package com.company.project.module.familytree.dto.request;

import java.util.List;
import java.util.Map;

public final class GenealogyImportCommands {
    private GenealogyImportCommands() {}

    public record Create(
            Long sourceTreeId,
            Long sourceBranchId,
            Long targetClanId,
            List<String> fields,
            List<Long> evidenceIds,
            List<Long> excludedMemberIds) {}

    public record Disclosure(
            long expectedVersion,
            String side,
            Long targetTreeId,
            List<String> fields,
            List<Long> memberIds,
            List<Long> evidenceIds,
            List<Long> excludedMemberIds) {}

    public record Plan(
            long expectedVersion,
            List<MemberChoice> members,
            List<DistinctPair> distinctPairs,
            Connection connection,
            BranchPlacement branch,
            String visibility,
            Map<String, String> dependencies,
            Review review) {
        public Plan(long expectedVersion, List<MemberChoice> members, List<DistinctPair> distinctPairs,
                Connection connection, BranchPlacement branch, String visibility, Map<String, String> dependencies) {
            this(expectedVersion, members, distinctPairs, connection, branch, visibility, dependencies, null);
        }
    }

    public record Draft(long expectedVersion, List<MatchDecision> decisions, Long rootSourceMemberId,
            String branchName, String visibility) {}

    public record MatchDecision(Long sourceId, Long targetId, boolean reviewed) {}

    public record MatchSuggestion(Long sourceId, Long targetId, List<String> reasons,
            List<String> conflicts, boolean suggested) {}

    public record Review(List<MatchDecision> decisions, List<MatchSuggestion> suggestions) {}

    public record MemberChoice(
            Long sourceId,
            Long targetId,
            Map<String, FieldChoice> fields,
            List<Long> identityEvidenceIds,
            String identityReason) {}

    public record FieldChoice(String take, List<Long> evidenceIds, String reason) {}

    public record DistinctPair(Long sourceId, Long targetId, String reason) {}

    public record Connection(
            String type,
            Long sourceId,
            Long targetId,
            String kind,
            String role,
            List<Long> evidenceIds,
            String note) {}

    public record BranchPlacement(
            Long rootSourceMemberId, Long existingBranchId, Long parentBranchId, String name) {}

    public record Command(long expectedVersion, String previewHash, String side, String reason) {}
}
