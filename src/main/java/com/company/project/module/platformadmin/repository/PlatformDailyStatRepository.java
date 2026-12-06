package com.company.project.module.platformadmin.repository;

import com.company.project.module.platformadmin.entity.PlatformDailyStat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface PlatformDailyStatRepository extends JpaRepository<PlatformDailyStat, LocalDate> {
    List<PlatformDailyStat> findTop30ByOrderByStatDateDesc();
}
