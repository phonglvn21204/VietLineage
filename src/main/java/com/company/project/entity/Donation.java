package com.company.project.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import com.company.project.entity.enums.DonationStatus;

@Entity
@Table(name = "donations")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class Donation extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "donor_id", nullable = false)
    private User donor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false)
    private Clan clan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id")
    private Event event;

    @Column(nullable = false)
    private BigDecimal amount;

    private String currency;

    private String message;

    @Enumerated(EnumType.STRING)
    private DonationStatus status;

    private LocalDateTime donatedAt;
}
