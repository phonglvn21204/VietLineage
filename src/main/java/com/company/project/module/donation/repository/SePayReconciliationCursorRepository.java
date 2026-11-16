package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.SePayReconciliationCursor;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SePayReconciliationCursorRepository extends JpaRepository<SePayReconciliationCursor, Long> {
    Optional<SePayReconciliationCursor> findByEnvironmentAndBankAccountXid(String environment, String bankAccountXid);

    List<SePayReconciliationCursor> findByEnvironment(String environment);

    @Query(value = "select id from donation_sepay_reconciliation_cursors "
            + "where environment=:environment and bank_account_xid=:account for update", nativeQuery = true)
    Optional<Long> lockId(@Param("environment") String environment, @Param("account") String bankAccountXid);
}
