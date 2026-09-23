package com.company.project.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import com.company.project.entity.enums.InvitationStatus;

@Entity
@Table(name = "invitations")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class Invitation extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false)
    private Clan clan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "inviter_id", nullable = false)
    private User inviter;

    @Column(nullable = false)
    private String inviteeEmail;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invitee_id")
    private User invitee;

    @Column(nullable = false, unique = true)
    private String inviteCode;

    @Enumerated(EnumType.STRING)
    private InvitationStatus status;

    private LocalDateTime expiredAt;

    /** Old invitations cannot be trusted: caller forged inviterId before hardening. */
    @Column(name = "trusted_issuance", nullable = false, columnDefinition = "boolean default false")
    @Builder.Default
    private boolean trustedIssuance = false;
}
