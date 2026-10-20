package com.company.project.module.familytree.model;

import com.company.project.module.familytree.dto.response.KinshipResponse.Relation;

import java.util.List;

public record KinshipAnalysis(
        List<Relation> relations, boolean limited, boolean conflictingAssertion) {
    public KinshipAnalysis {
        relations = List.copyOf(relations);
    }
}
