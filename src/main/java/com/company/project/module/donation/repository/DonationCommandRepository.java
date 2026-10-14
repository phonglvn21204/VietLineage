package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.DonationCommand;
import com.company.project.module.donation.enums.DonationCommandOperation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface DonationCommandRepository extends JpaRepository<DonationCommand, Long> {
    Optional<DonationCommand> findByPrincipalIdAndOperationAndIdempotencyKey(Long principal, DonationCommandOperation operation, String key);
}
