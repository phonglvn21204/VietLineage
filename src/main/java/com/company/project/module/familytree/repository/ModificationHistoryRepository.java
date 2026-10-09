package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.ModificationHistory;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ModificationHistoryRepository extends JpaRepository<ModificationHistory, Long> {
    Page<ModificationHistory> findByFamilyTreeId(Long treeId, Pageable page);
}
