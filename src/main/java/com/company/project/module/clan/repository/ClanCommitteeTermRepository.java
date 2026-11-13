package com.company.project.module.clan.repository;

import com.company.project.module.clan.entity.ClanCommitteeTerm;
import com.company.project.module.clan.enums.ClanTermStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ClanCommitteeTermRepository extends JpaRepository<ClanCommitteeTerm, Long> {
    List<ClanCommitteeTerm> findByClanIdOrderByTermStartDateDesc(Long clanId);

    Page<ClanCommitteeTerm> findByClanId(Long clanId, Pageable pageable);

    Optional<ClanCommitteeTerm> findByClanIdAndStatus(Long clanId, ClanTermStatus status);

    boolean existsByClanIdAndStatus(Long clanId, ClanTermStatus status);
}
