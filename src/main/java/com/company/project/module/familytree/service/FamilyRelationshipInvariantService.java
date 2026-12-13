package com.company.project.module.familytree.service;

import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;

import java.util.List;

/** Writers validate persisted invariants in their transaction after locking the tree. */
public interface FamilyRelationshipInvariantService {
    void validate(FamilyRelationship edge);

    void validateUpdate(FamilyRelationship previous, FamilyRelationship candidate);

    void validateAll(List<FamilyRelationship> finalEdges);

    void validateNewPartnerships(List<FamilyRelationship> finalEdges, List<FamilyRelationship> newEdges);

    void validateMemberDates(FamilyMember member);

    String canonicalKey(FamilyRelationship edge);
}
