package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.SePayBankEvent;
import java.util.List;
import java.util.Optional;
import java.time.LocalDateTime;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SePayBankEventRepository extends JpaRepository<SePayBankEvent, Long> {
    Optional<SePayBankEvent> findByEnvironmentAndBankAccountXidAndTransactionId(
            String environment, String bankAccountXid, String transactionId);

    @Query(value = "select id from donation_sepay_bank_events where id=:id for update", nativeQuery = true)
    Optional<Long> lockId(@Param("id") Long id);

    @Query("select e.id from SePayBankEvent e where e.environment=:environment and e.status='RECEIVED' order by e.id")
    List<Long> pending(@Param("environment") String environment, Pageable page);

    @Query("select e.id from SePayBankEvent e where e.environment=:environment "
            + "and e.status='REVIEW_REQUIRED' and e.reason='INVALID_BANK_TIME' "
            + "and e.reviewedById is null and e.reviewReason is null and e.bankOccurredAt<=:now "
            + "and exists (select i.id from DonationPaymentIntent i where i.donation.id=e.donationId "
            + "and e.bankOccurredAt>=i.issuedAt and e.bankOccurredAt<i.expiresAt) order by e.id")
    List<Long> recoverableClockErrors(@Param("environment") String environment,
            @Param("now") LocalDateTime now, Pageable page);
}
