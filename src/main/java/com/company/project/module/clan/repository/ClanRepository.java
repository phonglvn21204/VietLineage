package com.company.project.module.clan.repository;

import com.company.project.module.clan.entity.Clan;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ClanRepository extends JpaRepository<Clan, Long> {
    Optional<Clan> findByCode(String code);
    boolean existsByCode(String code);
}

