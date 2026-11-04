package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.GenealogyLinkRequest;
import com.company.project.module.familytree.enums.GenealogyLinkStatus;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface GenealogyLinkRequestRepository extends JpaRepository<GenealogyLinkRequest, Long> {

    @Query("SELECT r FROM GenealogyLinkRequest r WHERE r.targetClan.id = :clanId AND (:status IS NULL OR r.status = :status)")
    Page<GenealogyLinkRequest> findIncoming(
            @Param("clanId") Long clanId,
            @Param("status") GenealogyLinkStatus status,
            Pageable pageable);

    @Query("SELECT r FROM GenealogyLinkRequest r WHERE r.sourceClan.id = :clanId AND (:status IS NULL OR r.status = :status)")
    Page<GenealogyLinkRequest> findOutgoing(
            @Param("clanId") Long clanId,
            @Param("status") GenealogyLinkStatus status,
            Pageable pageable);

    @Query("SELECT r FROM GenealogyLinkRequest r WHERE (r.sourceClan.id = :clanId OR r.targetClan.id = :clanId) AND (:status IS NULL OR r.status = :status)")
    Page<GenealogyLinkRequest> findAllByClan(
            @Param("clanId") Long clanId,
            @Param("status") GenealogyLinkStatus status,
            Pageable pageable);

    @Query("SELECT r FROM GenealogyLinkRequest r WHERE "
            + "((r.sourceClan.id = :clan1 AND r.targetClan.id = :clan2) OR (r.sourceClan.id = :clan2 AND r.targetClan.id = :clan1)) "
            + "AND r.status = 'ACCEPTED'")
    List<GenealogyLinkRequest> findAcceptedLinksBetweenClans(
            @Param("clan1") Long clan1,
            @Param("clan2") Long clan2);

    @Query("SELECT COUNT(r) > 0 FROM GenealogyLinkRequest r WHERE "
            + "((r.sourceClan.id = :clan1 AND r.targetClan.id = :clan2) OR (r.sourceClan.id = :clan2 AND r.targetClan.id = :clan1)) "
            + "AND r.status = 'ACCEPTED'")
    boolean hasAcceptedLinkBetweenClans(
            @Param("clan1") Long clan1,
            @Param("clan2") Long clan2);

    @Query("SELECT COUNT(r) > 0 FROM GenealogyLinkRequest r WHERE "
            + "((r.sourceMember.id = :m1 AND r.targetMember.id = :m2) OR (r.sourceMember.id = :m2 AND r.targetMember.id = :m1)) "
            + "AND r.status IN ('PENDING', 'ACCEPTED')")
    boolean existsActiveLinkBetweenMembers(
            @Param("m1") Long m1,
            @Param("m2") Long m2);
}
