package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.ClanSharingGrant;
import com.company.project.module.familytree.enums.ClanSharingGrantStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ClanSharingGrantRepository extends JpaRepository<ClanSharingGrant, Long> {

    @Query("SELECT g FROM ClanSharingGrant g WHERE g.granterClan.id = :granterId AND g.granteeClan.id = :granteeId AND g.status = :status")
    List<ClanSharingGrant> findGrants(
            @Param("granterId") Long granterId,
            @Param("granteeId") Long granteeId,
            @Param("status") ClanSharingGrantStatus status);

    @Query("SELECT COUNT(g) > 0 FROM ClanSharingGrant g WHERE g.granterClan.id = :granterId AND g.granteeClan.id = :granteeId AND g.status = 'ACTIVE'")
    boolean hasActiveGrant(
            @Param("granterId") Long granterId,
            @Param("granteeId") Long granteeId);

    Optional<ClanSharingGrant> findByGranterClanIdAndGranteeClanIdAndLinkRequestId(
            Long granterId,
            Long granteeId,
            Long linkRequestId);

    List<ClanSharingGrant> findAllByLinkRequestId(Long linkRequestId);
}
