package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.GenealogyImportMapping;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GenealogyImportMappingRepository
        extends JpaRepository<GenealogyImportMapping, Long> {
    List<GenealogyImportMapping> findByImportIdOrderById(Long importId);
}
