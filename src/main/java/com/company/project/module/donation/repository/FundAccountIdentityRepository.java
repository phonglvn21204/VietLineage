package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.FundAccountIdentity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface FundAccountIdentityRepository extends JpaRepository<FundAccountIdentity, Long> {
    Optional<FundAccountIdentity> findByBankSourceAndAccountNumber(String bankSource, String accountNumber);
}
