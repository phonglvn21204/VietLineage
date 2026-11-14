package com.company.project.module.familytree.dto.response;

import java.util.List;

public record MemberDuplicateCheckResponse(Long treeId, int total, List<Candidate> candidates) {
    public record Parent(Long id, String fullName) {}
    public record Candidate(Long memberId, String fullName, Integer birthYear,
            List<Parent> parents, boolean exactName, boolean sharedParent, boolean sameBirthYear) {}
}
