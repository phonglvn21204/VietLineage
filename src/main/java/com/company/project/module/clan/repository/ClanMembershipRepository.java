package com.company.project.module.clan.repository;

import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.enums.MembershipStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ClanMembershipRepository extends JpaRepository<ClanMembership, Long> {
    Optional<ClanMembership> findByUserIdAndClanId(Long userId, Long clanId);

    boolean existsByUserIdAndClanId(Long userId, Long clanId);

    boolean existsByUserIdAndClanIdAndStatus(Long userId, Long clanId, MembershipStatus status);

    Page<ClanMembership> findByClanId(Long clanId, Pageable pageable);

    Page<ClanMembership> findByClanIdAndStatus(Long clanId, MembershipStatus status, Pageable pageable);

    Page<ClanMembership> findByUserId(Long userId, Pageable pageable);
}

