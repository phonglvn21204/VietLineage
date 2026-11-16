package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.DonationFinancialEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.Collection;

public interface DonationFinancialEntryRepository extends JpaRepository<DonationFinancialEntry, Long> {
    Optional<DonationFinancialEntry> findByDonationIdAndResultVersion(Long donation, long version);
    Optional<DonationFinancialEntry> findByIdAndDonationId(Long id, Long donation);
    Optional<DonationFinancialEntry> findFirstByDonationIdAndKindOrderByIdAsc(Long donation, String kind);
    Optional<DonationFinancialEntry> findFirstByDonationIdAndKindInOrderByIdAsc(Long donation, Collection<String> kinds);
    Optional<DonationFinancialEntry> findFirstByProviderEventId(Long eventId);
    boolean existsByDonationCampaignIdAndSource(Long campaignId, String source);
    Optional<DonationFinancialEntry> findFirstByParentEntryIdOrderByIdDesc(Long parent);
    boolean existsByProofId(Long proof);
    Page<DonationFinancialEntry> findByDonationId(Long donation, Pageable page);
    Page<DonationFinancialEntry> findByDonationIdAndKind(Long donation, String kind, Pageable page);
}
