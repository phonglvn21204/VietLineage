package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.DonationRefundRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface DonationRefundRequestRepository extends JpaRepository<DonationRefundRequest, Long> {
    Optional<DonationRefundRequest> findByIdAndDonationId(Long id, Long donation);
    Page<DonationRefundRequest> findByDonationId(Long donation, Pageable page);
}
