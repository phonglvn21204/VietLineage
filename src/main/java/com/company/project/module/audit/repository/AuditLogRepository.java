package com.company.project.module.audit.repository;

import com.company.project.module.audit.entity.AuditLog;
import java.time.LocalDateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    /**
     * Platform-admin scoped read. Action matches by prefix; everything else is
     * exact and optional. GET-only semantics.
     */
    @Query("select a from AuditLog a where (:actor is null or (a.actor is not null and a.actor.id = :actor)) "
            + "and (:type is null or a.entityType = :type) "
            + "and (:action is null or lower(a.action) like lower(concat(cast(:action as string), '%'))) "
            + "and (:entity is null or a.entityId = :entity) "
            + "and (cast(:fromT as timestamp) is null or a.createdAt >= :fromT) "
            + "and (cast(:toT as timestamp) is null or a.createdAt <= :toT)")
    Page<AuditLog> searchForAdministration(@Param("actor") Long actorId, @Param("type") String entityType,
            @Param("action") String action, @Param("entity") Long entityId, @Param("fromT") LocalDateTime from,
            @Param("toT") LocalDateTime to, Pageable pageable);
}
