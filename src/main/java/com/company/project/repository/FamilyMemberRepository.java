package com.company.project.repository;

import com.company.project.entity.FamilyMember;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface FamilyMemberRepository extends JpaRepository<FamilyMember, Long> {
    Page<FamilyMember> findByFamilyTreeId(Long familyTreeId, Pageable pageable);
}
