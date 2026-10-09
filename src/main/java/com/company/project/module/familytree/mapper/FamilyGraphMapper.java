package com.company.project.module.familytree.mapper;

import com.company.project.module.familytree.dto.response.FamilyGraphResponse;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;

import org.mapstruct.Mapper;

/** Maps the authorized internal read model to the stable HTTP representation. */
@Mapper(componentModel = "spring")
public interface FamilyGraphMapper {
    FamilyGraphResponse.Node toNode(FamilyGraphSnapshot.Node source);

    FamilyGraphResponse.Edge toEdge(FamilyGraphSnapshot.Edge source);

    FamilyGraphResponse.Bounds toBounds(FamilyGraphSnapshot.Bounds source);
}
