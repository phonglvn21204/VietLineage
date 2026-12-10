package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.FamilyBranch;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import java.util.Optional;

public interface FamilyBranchRepository extends JpaRepository<FamilyBranch, Long>, JpaSpecificationExecutor<FamilyBranch> {
    @EntityGraph(attributePaths = {"rootMember", "parentBranch"})
    Page<FamilyBranch> findByTreeId(Long treeId, Pageable pageable);
    Optional<FamilyBranch> findByIdAndTreeId(Long id, Long treeId);
    boolean existsByRootMemberId(Long memberId);
}
