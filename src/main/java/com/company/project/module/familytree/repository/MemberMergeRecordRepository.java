package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.MemberMergeRecord;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MemberMergeRecordRepository extends JpaRepository<MemberMergeRecord, Long> {
    Optional<MemberMergeRecord> findByIdAndFamilyTreeId(Long id, Long treeId);

    List<MemberMergeRecord> findByFamilyTreeId(Long treeId);
}
