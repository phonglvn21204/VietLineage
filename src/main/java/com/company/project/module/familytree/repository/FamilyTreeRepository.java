package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.FamilyTree;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface FamilyTreeRepository extends JpaRepository<FamilyTree, Long> {
    Page<FamilyTree> findByClanId(Long clanId, Pageable pageable);
    long countByClanId(Long clanId);

    // Scalar locking avoids loading a stale tree before waiting for the clan writer.
    @Query(value = "select id from clans where id = (select clan_id from family_trees where id = :treeId) for update", nativeQuery = true)
    Optional<Long> lockClanByTreeId(@Param("treeId") Long treeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<FamilyTree> findOneById(Long id);
}
