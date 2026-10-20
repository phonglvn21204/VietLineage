package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.DonationProofUpload;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface DonationProofUploadRepository extends JpaRepository<DonationProofUpload, Long> {
    @Query(value = "select id from donation_proof_uploads where id=:id and donation_id=:donation for update", nativeQuery = true)
    Optional<Long> lockId(@Param("id") Long id, @Param("donation") Long donation);
}
