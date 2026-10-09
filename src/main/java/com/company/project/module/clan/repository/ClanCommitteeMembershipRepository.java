package com.company.project.module.clan.repository;

import com.company.project.module.clan.entity.ClanCommitteeMembership;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ClanCommitteeMembershipRepository extends JpaRepository<ClanCommitteeMembership, Long> {
    Page<ClanCommitteeMembership> findByTermId(Long termId, Pageable pageable);

    Page<ClanCommitteeMembership> findByMemberId(Long memberId, Pageable pageable);
}

