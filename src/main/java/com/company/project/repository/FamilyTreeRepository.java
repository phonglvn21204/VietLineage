package com.company.project.repository;

import com.company.project.entity.FamilyTree;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface FamilyTreeRepository extends JpaRepository<FamilyTree, Long> {
    Page<FamilyTree> findByClanId(Long clanId, Pageable pageable);
}
