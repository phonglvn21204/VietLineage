package com.company.project.module.event.repository;

import com.company.project.module.event.entity.Event;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Restricts location deletion while events reference the location.
 */
@Repository
public interface EventRepository extends JpaRepository<Event, Long> {
    boolean existsByLocationId(Long locationId);
}

