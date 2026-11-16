package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.DonationSandboxRefund;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DonationSandboxRefundRepository
        extends JpaRepository<DonationSandboxRefund, Long> {
    Optional<DonationSandboxRefund> findByActorIdAndIdempotencyKey(Long actorId, String key);

    Optional<DonationSandboxRefund> findByTransferCode(String code);

    boolean existsByRequestIdAndStatusNot(Long requestId, String status);

    List<DonationSandboxRefund> findByRequestIdOrderByIdDesc(Long requestId);
}
