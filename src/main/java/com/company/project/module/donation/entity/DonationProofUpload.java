package com.company.project.module.donation.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.donation.enums.DonationProofPurpose;
import com.company.project.module.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Check;

@Entity
@Table(name = "donation_proof_uploads", uniqueConstraints = {
    @UniqueConstraint(name = "uk_donation_pending_key", columnNames = {"pending_key"})
})
@Check(name = "ck_donation_proof_upload", constraints = "version >= 0 and expected_donation_version >= 0 and size_bytes between 1 and 5242880 and mime in ('image/jpeg','image/png','image/webp') and state in ('PENDING','VERIFYING','VERIFIED','FAILED') and ((purpose = 'REFUND_TRANSFER' and refund_request_id is not null and transfer_entry_id is null) or (purpose in ('DONOR_RECEIPT','REVIEW','ADJUSTMENT') and refund_request_id is null and transfer_entry_id is null) or (purpose = 'REFUND_DISPUTE' and refund_request_id is null and transfer_entry_id is not null))")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DonationProofUpload extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    private long version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "donation_id", nullable = false, foreignKey = @ForeignKey(name = "fk_upload_donation"))
    private Donation donation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id", nullable = false, foreignKey = @ForeignKey(name = "fk_upload_actor"))
    private User actor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "refund_request_id", nullable = true, foreignKey = @ForeignKey(name = "fk_upload_refund"))
    private DonationRefundRequest refundRequest;

    @Column(name = "transfer_entry_id", updatable = false)
    private Long transferEntryId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private DonationProofPurpose purpose;

    @Column(nullable = false)
    private long expectedDonationVersion;

    @Column(nullable = false)
    private long sizeBytes;

    @Column(nullable = false, length = 32)
    private String mime;

    @Column(nullable = false, length = 16)
    private String state;

    @Column(nullable = false, length = 255)
    private String pendingKey;

    @Column(length = 36)
    private String claimToken;

    @Column(length = 255)
    private String sealedKey;

    @Column(nullable = false)
    private Instant expiresAt;

    @Column
    private Instant leaseUntil;

    @Column
    private Long proofId;

}
