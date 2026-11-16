package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.DonationPaymentIntent;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DonationPaymentIntentRepository extends JpaRepository<DonationPaymentIntent, Long> {
    Optional<DonationPaymentIntent> findByDonationId(Long donationId);

    Optional<DonationPaymentIntent> findByPaymentCode(String paymentCode);
}
