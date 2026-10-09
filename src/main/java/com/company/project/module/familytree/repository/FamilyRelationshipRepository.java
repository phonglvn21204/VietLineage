package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.enums.RelationshipStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

public interface FamilyRelationshipRepository
        extends JpaRepository<FamilyRelationship, Long>,
                JpaSpecificationExecutor<FamilyRelationship> {
    @EntityGraph(attributePaths = {"fromMember", "toMember"})
    List<FamilyRelationship> findByFamilyTreeIdAndStatus(Long treeId, RelationshipStatus status);

    Optional<FamilyRelationship> findByIdAndFamilyTreeId(Long id, Long treeId);

    @Override
    @EntityGraph(attributePaths = {"fromMember", "toMember"})
    Page<FamilyRelationship> findAll(Specification<FamilyRelationship> spec, Pageable pageable);
}
