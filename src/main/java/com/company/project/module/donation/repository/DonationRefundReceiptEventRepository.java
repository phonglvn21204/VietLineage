package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.DonationRefundReceiptEvent;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DonationRefundReceiptEventRepository extends JpaRepository<DonationRefundReceiptEvent, Long> {
    Optional<DonationRefundReceiptEvent> findFirstByTransferEntryIdOrderByIdDesc(Long transferEntryId);
    Optional<DonationRefundReceiptEvent> findByTransferEntryIdAndActorIdAndCommandKey(
            Long transferEntryId, Long actorId, String commandKey);
    boolean existsByProofId(Long proofId);
    boolean existsByTransferEntryIdAndProofId(Long transferEntryId, Long proofId);
    List<DonationRefundReceiptEvent> findTop50ByTransferEntryIdOrderByIdDesc(Long transferEntryId);
}
