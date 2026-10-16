package com.company.project.module.moderation.repository;

import com.company.project.module.moderation.entity.Report;
import com.company.project.module.moderation.enums.ReportOrigin;
import com.company.project.module.moderation.enums.ReportStatus;
import com.company.project.module.moderation.model.ReportScope;
import com.company.project.module.moderation.model.ReportPageEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ReportRepository extends JpaRepository<Report, Long> {
    String SCOPE = "select new com.company.project.module.moderation.model.ReportScope("
            + "r.id,r.reporter.id,r.clanId,r.targetType,r.targetId,r.liveClanId,r.liveTreeId,"
            + "r.liveWebsiteId,r.livePostId,r.liveMemberId,r.liveRelationshipId) from Report r "
            + "where r.recordOrigin=com.company.project.module.moderation.enums.ReportOrigin.MVP ";

    @Query(SCOPE + "and r.id=:id and r.reporter.id=:user")
    Optional<ReportScope> ownScope(@Param("id") Long id, @Param("user") Long userId);

    @Query(SCOPE + "and r.id=:id and r.clanId=:clan")
    Optional<ReportScope> managedScope(@Param("id") Long id, @Param("clan") Long clanId);

    String PAGE = "select new com.company.project.module.moderation.model.ReportPageEntry("
            + "r.id,r.version,r.status,r.submittedAt,r.changedAt,r.outcomeCode)";
    String TRUSTED_PAGE = " from Report r where r.recordOrigin=com.company.project.module.moderation.enums.ReportOrigin.MVP ";
    String OWN_PAGE = TRUSTED_PAGE + "and r.reporter.id=:user and (:status is null or r.status=:status)";
    String OWNER_PAGE = TRUSTED_PAGE + "and r.clanId=:clan and (:status is null or r.status=:status)";

    @Query(value = PAGE + OWN_PAGE, countQuery = "select count(r.id)" + OWN_PAGE)
    Page<ReportPageEntry> ownPage(@Param("user") Long userId, @Param("status") ReportStatus status, Pageable page);

    @Query(value = PAGE + OWNER_PAGE, countQuery = "select count(r.id)" + OWNER_PAGE)
    Page<ReportPageEntry> managedPage(@Param("clan") Long clanId, @Param("status") ReportStatus status, Pageable page);

    Optional<Report> findByReporterIdAndRequestIdAndRecordOrigin(Long reporterId, UUID requestId, ReportOrigin origin);

    boolean existsByReporterIdAndOpenTargetTypeAndOpenTargetIdAndRecordOrigin(
            Long reporterId, String type, Long targetId, ReportOrigin origin);

    Optional<Report> findByIdAndReporterIdAndRecordOrigin(Long id, Long reporterId, ReportOrigin origin);

    Page<Report> findByReporterIdAndRecordOrigin(Long reporterId, ReportOrigin origin, Pageable pageable);

    Page<Report> findByClanIdAndRecordOrigin(Long clanId, ReportOrigin origin, Pageable pageable);

    Page<Report> findByClanIdAndRecordOriginAndStatus(Long clanId, ReportOrigin origin, ReportStatus status, Pageable pageable);

    // Hydration follows this scalar lock; callers must refresh and recheck current target access.
    @Query(value = "select id from reports where id=:id and clan_id=:clan and record_origin='MVP' for update", nativeQuery = true)
    Optional<Long> lockId(@Param("id") Long id, @Param("clan") Long clanId);
}
