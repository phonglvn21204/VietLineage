package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.BankHubConnection;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BankHubConnectionRepository extends JpaRepository<BankHubConnection, Long> {
    Optional<BankHubConnection> findByClanId(Long clanId);

    Optional<BankHubConnection> findByEnvironmentAndCompanyId(String environment, String companyId);

    Optional<BankHubConnection> findByEnvironmentAndLinkTokenXid(String environment, String linkTokenXid);
}
