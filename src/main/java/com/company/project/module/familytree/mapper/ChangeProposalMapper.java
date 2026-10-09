package com.company.project.module.familytree.mapper;

import com.company.project.module.familytree.dto.response.GenealogyHistoryResponse;
import com.company.project.module.familytree.dto.response.ProposalResponse;
import com.company.project.module.familytree.entity.ChangeProposal;
import com.company.project.module.familytree.entity.ModificationHistory;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ChangeProposalMapper {
    @Mapping(target = "treeId", source = "familyTree.id")
    @Mapping(target = "proposerId", source = "proposer.id")
    ProposalResponse response(ChangeProposal proposal);

    @Mapping(target = "actorId", source = "actor.id")
    GenealogyHistoryResponse history(ModificationHistory history);
}
