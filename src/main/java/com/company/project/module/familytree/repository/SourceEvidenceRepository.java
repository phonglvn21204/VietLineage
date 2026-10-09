package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.SourceEvidence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

public interface SourceEvidenceRepository
        extends JpaRepository<SourceEvidence, Long>, JpaSpecificationExecutor<SourceEvidence> {
    @Override
    @EntityGraph(attributePaths = {"familyMember", "providedBy", "checkedBy"})
    Page<SourceEvidence> findAll(Specification<SourceEvidence> spec, Pageable page);

    List<SourceEvidence> findByFamilyMemberId(Long memberId);
}
