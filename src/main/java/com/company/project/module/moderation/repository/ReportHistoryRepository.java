package com.company.project.module.moderation.repository;

import com.company.project.module.moderation.entity.ReportHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ReportHistoryRepository extends JpaRepository<ReportHistory, Long> {
    List<ReportHistory> findByReportIdOrderByIdAsc(Long reportId);
}
