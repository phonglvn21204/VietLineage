package com.company.project.module.familytree.service;

import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;

import java.util.List;

/** Writers validate persisted invariants in their transaction after locking the tree. */
public interface FamilyRelationshipInvariantService {
    void validate(FamilyRelationship edge);

    void validateAll(List<FamilyRelationship> finalEdges);

    void validateMemberDates(FamilyMember member);

    String canonicalKey(FamilyRelationship edge);
}
