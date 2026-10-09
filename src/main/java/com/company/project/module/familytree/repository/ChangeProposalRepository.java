package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.ChangeProposal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface ChangeProposalRepository
        extends JpaRepository<ChangeProposal, Long>, JpaSpecificationExecutor<ChangeProposal> {
    Optional<ChangeProposal> findByIdAndFamilyTreeId(Long id, Long treeId);

    @Override
    @EntityGraph(
            attributePaths = {"proposer", "subjectMember", "otherMember", "targetRelationship"})
    Page<ChangeProposal> findAll(Specification<ChangeProposal> scope, Pageable page);
}
