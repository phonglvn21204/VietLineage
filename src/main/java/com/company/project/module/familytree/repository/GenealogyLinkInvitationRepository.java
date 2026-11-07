package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.GenealogyLinkInvitation;
import com.company.project.module.familytree.enums.GenealogyLinkInvitationStatus;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface GenealogyLinkInvitationRepository extends JpaRepository<GenealogyLinkInvitation, Long> {

    Optional<GenealogyLinkInvitation> findByCode(String code);

    boolean existsByCode(String code);

    @Query("SELECT i FROM GenealogyLinkInvitation i WHERE i.clan.id = :clanId AND (:status IS NULL OR i.status = :status)")
    Page<GenealogyLinkInvitation> findAllByClanId(
            @Param("clanId") Long clanId,
            @Param("status") GenealogyLinkInvitationStatus status,
            Pageable pageable);
}
