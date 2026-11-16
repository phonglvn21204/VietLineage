package com.company.project.module.donation.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.donation.enums.RefundRequestStatus;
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
import jakarta.persistence.Version;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Check;

@Entity
@Table(name = "donation_refund_requests")
@Check(name = "ck_donation_refund_amounts", constraints = "version >= 0 and requested_amount > 0 and requested_amount <= 999999999999 and requested_amount = floor(requested_amount) and approved_amount >= 0 and completed_amount >= 0 and released_amount >= 0 and approved_amount = floor(approved_amount) and completed_amount = floor(completed_amount) and released_amount = floor(released_amount) and completed_amount + released_amount <= approved_amount and approved_amount <= requested_amount and ((status in ('REQUESTED','REJECTED','WITHDRAWN') and approved_amount = 0) or (status = 'APPROVED' and approved_amount > 0 and completed_amount = 0 and released_amount = 0) or (status = 'PARTIALLY_COMPLETED' and completed_amount > 0 and completed_amount < approved_amount and released_amount = 0) or (status = 'COMPLETED' and completed_amount = approved_amount and approved_amount > 0 and released_amount = 0) or (status = 'RELEASED' and released_amount = approved_amount and approved_amount > 0 and completed_amount = 0) or (status = 'PARTIALLY_RELEASED' and completed_amount > 0 and released_amount > 0 and completed_amount + released_amount = approved_amount))")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DonationRefundRequest extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    private long version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "donation_id", nullable = false, foreignKey = @ForeignKey(name = "fk_refund_donation"))
    private Donation donation;

    @Column(nullable = false, updatable = false, columnDefinition = "numeric")
    private BigDecimal requestedAmount;

    @Column(nullable = false, columnDefinition = "numeric")
    private BigDecimal approvedAmount;

    @Column(nullable = false, columnDefinition = "numeric")
    private BigDecimal completedAmount;

    @Column(nullable = false, columnDefinition = "numeric")
    private BigDecimal releasedAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private RefundRequestStatus status;

    @Column(length = 20, updatable = false)
    private String destinationBankCode;

    @Column(length = 64, updatable = false)
    private String destinationAccountNumber;

    @Column(length = 120, updatable = false)
    private String destinationHolderName;

    @Column(length = 2000, updatable = false)
    private String requestReason;

    @Column(length = 2000)
    private String decisionReason;

}
