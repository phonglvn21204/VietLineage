package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.DonationFinancialEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface DonationFinancialEntryRepository extends JpaRepository<DonationFinancialEntry, Long> {
    Optional<DonationFinancialEntry> findByDonationIdAndResultVersion(Long donation, long version);
    Optional<DonationFinancialEntry> findByIdAndDonationId(Long id, Long donation);
    Optional<DonationFinancialEntry> findFirstByDonationIdAndKindOrderByIdAsc(Long donation, String kind);
    Optional<DonationFinancialEntry> findFirstByParentEntryIdOrderByIdDesc(Long parent);
    boolean existsByProofId(Long proof);
    Page<DonationFinancialEntry> findByDonationId(Long donation, Pageable page);
    Page<DonationFinancialEntry> findByDonationIdAndKind(Long donation, String kind, Pageable page);
}
