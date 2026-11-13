package com.company.project.module.clan.repository;

import com.company.project.module.clan.entity.ClanCommitteeMembership;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ClanCommitteeMembershipRepository extends JpaRepository<ClanCommitteeMembership, Long> {
    @EntityGraph(attributePaths = {"familyMember", "user"})
    Page<ClanCommitteeMembership> findByTermId(Long termId, Pageable pageable);

    @EntityGraph(attributePaths = {"familyMember", "user"})
    List<ClanCommitteeMembership> findByTermId(Long termId);

    @EntityGraph(attributePaths = {"familyMember", "user"})
    Page<ClanCommitteeMembership> findByFamilyMemberId(Long familyMemberId, Pageable pageable);

    @EntityGraph(attributePaths = {"familyMember", "user"})
    Page<ClanCommitteeMembership> findByUserId(Long userId, Pageable pageable);

    boolean existsByTermIdAndFamilyMemberId(Long termId, Long familyMemberId);
}
