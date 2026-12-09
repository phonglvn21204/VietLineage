package com.company.project.module.clan.repository;

import com.company.project.module.clan.entity.SuccessionRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.List;
import java.util.Optional;

public interface SuccessionRequestRepository extends JpaRepository<SuccessionRequest, Long> {
    Optional<SuccessionRequest> findByIdAndClanId(Long id, Long clanId);
    List<SuccessionRequest> findByClanIdAndScopeKeyOrderByIdDesc(Long clanId, String scopeKey);
    Page<SuccessionRequest> findByClanId(Long clanId, Pageable pageable);
}
