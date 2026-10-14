package com.company.project.module.donation.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.donation.enums.DonationCommandOperation;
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
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.Immutable;

@Entity
@Table(name = "donation_commands", uniqueConstraints = @UniqueConstraint(
        name = "uk_donation_command", columnNames = {"principal_id", "operation", "idempotency_key"}))
@Check(name = "ck_donation_command", constraints = "result_version >= 0 and length(request_digest) = 64 "
        + "and length(trim(idempotency_key)) > 0 "
        + "and operation in ('CREATE_DONATION','REVIEW','APPROVE_REFUND','RECORD_REFUND','ADJUST','DISPOSITION',"
        + "'REQUEST_REFUND','WITHDRAW_REFUND','RELEASE_REFUND','OPEN_ISSUE','REVIEW_ISSUE','AMOUNT_CONSENT')")
@Immutable
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DonationCommand extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "principal_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_donation_command_principal"))
    private User principal;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32, updatable = false)
    private DonationCommandOperation operation;

    @Column(name = "idempotency_key", nullable = false, length = 128, updatable = false)
    private String idempotencyKey;

    @Column(name = "request_digest", nullable = false, length = 64, updatable = false)
    private String requestDigest;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "donation_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_donation_command_donation"))
    private Donation donation;

    @Column(name = "result_version", nullable = false, updatable = false)
    private long resultVersion;
}
