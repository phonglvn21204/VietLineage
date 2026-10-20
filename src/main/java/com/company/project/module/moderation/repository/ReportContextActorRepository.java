package com.company.project.module.moderation.repository;

import com.company.project.module.moderation.entity.ReportContextActor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ReportContextActorRepository extends JpaRepository<ReportContextActor, Long> {
    List<ReportContextActor> findByHistoryReportIdOrderByIdAsc(Long reportId);
}
