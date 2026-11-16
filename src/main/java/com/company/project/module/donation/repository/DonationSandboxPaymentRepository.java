package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.DonationSandboxPayment;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DonationSandboxPaymentRepository extends JpaRepository<DonationSandboxPayment, Long> {
    Optional<DonationSandboxPayment> findByDonationId(Long donationId);
    Optional<DonationSandboxPayment> findByActorIdAndIdempotencyKey(Long actorId, String key);
}
