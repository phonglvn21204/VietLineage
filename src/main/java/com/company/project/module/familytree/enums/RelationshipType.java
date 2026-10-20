package com.company.project.module.familytree.enums;

public enum RelationshipType {
    PARENT_CHILD,
    SPOUSE,
    PARTNER,
    GUARDIAN,
    FOSTER_CARE,
    SIBLING_ASSERTION,
    ANCESTOR_ASSERTION,
    ADOPTIVE_PARENT,
    ADOPTIVE_CHILD,
    SIBLING,
    GRANDPARENT_GRANDCHILD,
    OTHER;

    public static boolean isAncestry(RelationshipType type) {
        return type == PARENT_CHILD || type == ANCESTOR_ASSERTION;
    }

    public static boolean isPartnership(RelationshipType type) {
        return type == SPOUSE || type == PARTNER;
    }
}
