package com.company.project.module.event.repository;

import com.company.project.module.event.entity.EventRecurrenceSeries;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface EventRecurrenceSeriesRepository extends JpaRepository<EventRecurrenceSeries, Long> {
    Page<EventRecurrenceSeries> findByClanIdOrderByIdDesc(Long clanId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from EventRecurrenceSeries s where s.id = :id and s.clan.id = :clanId")
    Optional<EventRecurrenceSeries> lockScoped(@Param("id") Long id, @Param("clanId") Long clanId);
}
