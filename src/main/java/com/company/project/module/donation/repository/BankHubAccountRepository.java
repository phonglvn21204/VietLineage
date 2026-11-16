package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.BankHubAccount;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BankHubAccountRepository extends JpaRepository<BankHubAccount, Long> {
    Page<BankHubAccount> findByClanId(Long clanId, Pageable pageable);

    Optional<BankHubAccount> findByIdAndClanId(Long id, Long clanId);

    Optional<BankHubAccount> findByEnvironmentAndProviderAccountId(String environment, String providerAccountId);

    Optional<BankHubAccount> findByFundAccountId(Long fundAccountId);

    List<BankHubAccount> findByEnvironmentAndState(String environment, String state);

    List<BankHubAccount> findByEnvironment(String environment);
}
