package com.company.project.module.clan.repository;

import com.company.project.module.clan.entity.ClanHeritageLocation;
import com.company.project.module.clan.enums.HeritageLocationKind;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ClanHeritageLocationRepository extends JpaRepository<ClanHeritageLocation, Long> {
    List<ClanHeritageLocation> findByProfileIdOrderById(Long profileId);
    List<ClanHeritageLocation> findByProfileIdAndKind(Long profileId, HeritageLocationKind kind);
    boolean existsByLocationId(Long locationId);
}
