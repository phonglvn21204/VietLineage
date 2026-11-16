package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.BankHubEvent;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BankHubEventRepository extends JpaRepository<BankHubEvent, Long> {
    Optional<BankHubEvent> findByEnvironmentAndEventXid(String environment, String eventXid);

    List<BankHubEvent> findByEnvironmentAndStateAndNextAttemptAtLessThanEqualOrderByIdAsc(
            String environment, String state, Instant now, Pageable pageable);

    @Query("select max(e.occurredAt) from BankHubEvent e where e.environment=:environment "
            + "and e.providerAccountId=:account and e.eventType in ('BANK_ACCOUNT_UNLINKED','BANK_ACCOUNT_INACTIVATED')")
    Optional<Long> latestRevocationAt(@Param("environment") String environment, @Param("account") String providerAccountId);
}
