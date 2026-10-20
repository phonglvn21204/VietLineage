package com.company.project.module.familytree.support.kinship;

/** Order of the first member relative to the second, independent of either person's address. */
public enum RelativeOrder {
    OLDER,
    YOUNGER,
    UNKNOWN,
    CONFLICT;

    public RelativeOrder reverse() {
        return switch (this) {
            case OLDER -> YOUNGER;
            case YOUNGER -> OLDER;
            case UNKNOWN -> UNKNOWN;
            case CONFLICT -> CONFLICT;
        };
    }
}
