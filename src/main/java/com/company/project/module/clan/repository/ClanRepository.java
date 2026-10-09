package com.company.project.module.clan.repository;

import com.company.project.module.clan.entity.Clan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ClanRepository extends JpaRepository<Clan, Long> {
    Optional<Clan> findByCode(String code);

    boolean existsByCode(String code);
}

