package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.ChangeProposalStatus;
import com.company.project.module.familytree.enums.ProposalAction;

public record ProposalResponse(
        Long id,
        long version,
        Long treeId,
        Long proposerId,
        ProposalAction action,
        Long targetId,
        String title,
        String description,
        ChangeProposalStatus status,
        String payloadJson) {}
