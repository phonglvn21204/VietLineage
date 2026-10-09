package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.RelationshipEvidence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RelationshipEvidenceRepository extends JpaRepository<RelationshipEvidence, Long> {
    List<RelationshipEvidence> findByEvidenceId(Long id);

    void deleteByEvidenceId(Long id);
}
