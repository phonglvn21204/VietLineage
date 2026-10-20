package com.company.project.module.familytree.support.kinship;

import com.company.project.module.familytree.enums.Gender;

/**
 * The subject is the nephew/niece; order compares the parent's sibling with the reference parent.
 */
record ParentSiblingContext(
        Long subjectId,
        Long referenceParentId,
        Long parentSiblingId,
        String side,
        Gender parentSiblingGender,
        RelativeOrder order) {}
