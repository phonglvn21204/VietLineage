package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.GenealogyImport;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface GenealogyImportRepository extends JpaRepository<GenealogyImport, Long> {
    @Query("select i from GenealogyImport i where i.sourceClanId=:clanId or i.targetClanId=:clanId")
    Page<GenealogyImport> findForClan(Long clanId, Pageable pageable);
}
