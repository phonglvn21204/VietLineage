package com.company.project.module.donation.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

@Entity
@Table(name = "donation_refund_receipt_events", uniqueConstraints = {
    @UniqueConstraint(name = "uk_refund_receipt_command", columnNames = {"transfer_entry_id", "actor_id", "command_key"}),
    @UniqueConstraint(name = "uk_refund_receipt_previous", columnNames = {"transfer_entry_id", "previous_version"})
})
@Immutable
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DonationRefundReceiptEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long transferEntryId;

    @Column(nullable = false, updatable = false)
    private Long actorId;

    @Column(nullable = false, updatable = false)
    private long previousVersion;

    @Column(nullable = false, length = 128, updatable = false)
    private String commandKey;

    @Column(nullable = false, length = 32, updatable = false)
    private String state;

    @Column(unique = true, updatable = false)
    private Long proofId;

    @Column(length = 2000, updatable = false)
    private String reason;

    @Column(nullable = false, updatable = false)
    private LocalDateTime recordedAt;
}
