package com.company.project.module.clan.repository;

import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ClanRoleRepository extends JpaRepository<ClanRole, Long> {
    Optional<ClanRole> findByClanIdAndCode(Long clanId, ClanRoleType code);

    List<ClanRole> findByClanId(Long clanId);

    boolean existsByClanIdAndCode(Long clanId, ClanRoleType code);
}

