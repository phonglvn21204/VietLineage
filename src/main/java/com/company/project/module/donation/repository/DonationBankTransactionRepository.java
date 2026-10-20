package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.DonationBankTransaction;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DonationBankTransactionRepository extends JpaRepository<DonationBankTransaction, Long> {
    boolean existsByAccountIdentityIdAndDirectionAndReferenceNamespaceAndReferenceScopeAndReferenceValue(
            Long account, String direction, String namespace, String scope, String reference);
}
