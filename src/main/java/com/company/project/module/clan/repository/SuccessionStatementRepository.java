package com.company.project.module.clan.repository;

import com.company.project.module.clan.entity.SuccessionStatement;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface SuccessionStatementRepository extends JpaRepository<SuccessionStatement, Long> {
    List<SuccessionStatement> findByRequestIdOrderById(Long requestId);
}
