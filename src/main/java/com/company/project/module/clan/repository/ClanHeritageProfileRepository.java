package com.company.project.module.clan.repository;

import com.company.project.module.clan.entity.ClanHeritageProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface ClanHeritageProfileRepository extends JpaRepository<ClanHeritageProfile, Long> {
    Optional<ClanHeritageProfile> findByClanId(Long clanId);
    boolean existsByFounderMemberId(Long memberId);
}
