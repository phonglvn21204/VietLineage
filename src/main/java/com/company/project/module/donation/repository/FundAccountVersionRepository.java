package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.FundAccountVersion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface FundAccountVersionRepository extends JpaRepository<FundAccountVersion, Long> {
    Optional<FundAccountVersion> findFirstByFundAccountIdOrderByConfigVersionDesc(Long accountId);
}
