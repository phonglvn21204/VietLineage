package com.company.project.module.location.repository;

import com.company.project.module.location.entity.Location;
import com.company.project.module.location.enums.AncestralLocationType;
import com.company.project.module.location.enums.LocationVisibility;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Optional;

/**
 * Derived queries only. Visibility filtering happens in SQL so page totals
 * never leak the count of locations the caller may not see.
 */
@Repository
public interface LocationRepository extends JpaRepository<Location, Long> {
    Page<Location> findByClanIdAndVisibilityIn(
            Long clanId, Collection<LocationVisibility> visibilities, Pageable pageable);

    Page<Location> findByClanIdAndVisibilityInAndLocationType(
            Long clanId, Collection<LocationVisibility> visibilities,
            AncestralLocationType locationType, Pageable pageable);

    Optional<Location> findByIdAndClanId(Long id, Long clanId);

    Optional<Location> findByIdAndClanIdAndVisibilityIn(
            Long id, Long clanId, Collection<LocationVisibility> visibilities);

    long countByClanId(Long clanId);
}

