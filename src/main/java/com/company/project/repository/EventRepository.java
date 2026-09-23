package com.company.project.repository;

import com.company.project.entity.Event;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Restricts location deletion while events reference the location. */
@Repository
public interface EventRepository extends JpaRepository<Event, Long> {
    boolean existsByLocationId(Long locationId);
}
