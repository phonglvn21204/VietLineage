package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.GenealogyExcelImport;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface GenealogyExcelImportRepository extends JpaRepository<GenealogyExcelImport, Long> {
    Optional<GenealogyExcelImport> findByTreeIdAndIdempotencyKey(Long treeId, String key);
    boolean existsByTreeIdAndFileSha256(Long treeId, String hash);
}
