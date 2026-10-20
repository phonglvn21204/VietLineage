package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.DonationProof;
import com.company.project.module.donation.enums.DonationProofPurpose;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface DonationProofRepository extends JpaRepository<DonationProof, Long> {
    Optional<DonationProof> findByIdAndDonationId(Long id, Long donation);
    Page<DonationProof> findByDonationIdAndPurpose(Long donation, DonationProofPurpose purpose, Pageable page);
}
