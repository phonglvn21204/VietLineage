package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.FamilyTree;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface FamilyTreeRepository extends JpaRepository<FamilyTree, Long> {
    Page<FamilyTree> findByClanId(Long clanId, Pageable pageable);
    long countByClanId(Long clanId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<FamilyTree> findOneById(Long id);
}
