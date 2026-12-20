package com.company.project.module.clan.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "clan_inactivity_succession")
@Getter
@Setter
public class InactivitySuccession {
    @Id private Long clanId;
    @Version private long version;
    @Column(nullable = false) private Long ownerId;
    @Column(nullable = false) private long ownershipVersion;
    @Column(nullable = false) private Long planId;
    @Column(nullable = false) private long planRevision;
    @Column(nullable = false) private Long candidateId;
    @Column(nullable = false) private int inactiveDays;
    @Column(nullable = false) private int graceDays;
    @Column(nullable = false) private Instant configuredAt;
    @Column(nullable = false) private Instant lastActivityAt;
    private Instant warningAt;
    private Instant transferAfter;
    private Instant acceptedAt;
    @Column(nullable = false) private String status;
    @Column(nullable = false) private long noticeSequence;
}
