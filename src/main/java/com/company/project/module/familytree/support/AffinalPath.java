package com.company.project.module.familytree.support;

import com.company.project.module.familytree.enums.ParentRole;

/** A validated subject -> parent -> ancestor -> parent's sibling -> spouse explanation. */
record AffinalPath(
        Long subjectId,
        Long referenceParentId,
        Long commonAncestorId,
        Long parentSiblingId,
        Long spouseId,
        ParentRole parentRole,
        String basis) {}
