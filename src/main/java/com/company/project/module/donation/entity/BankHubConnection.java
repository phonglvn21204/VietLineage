package com.company.project.module.donation.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import org.hibernate.annotations.ColumnDefault;

/** One provider company per clan and environment; hosted URLs and tokens are never persisted. */
@Entity
@Table(name = "donation_bank_hub_connections", uniqueConstraints = {
        @UniqueConstraint(name = "uk_bank_hub_connection_clan", columnNames = "clan_id"),
        @UniqueConstraint(name = "uk_bank_hub_connection_company", columnNames = {"environment", "company_id"}),
        @UniqueConstraint(name = "uk_bank_hub_connection_token", columnNames = {"environment", "link_token_xid"})
})
@Check(name = "ck_bank_hub_connection", constraints = "version >= 0 and environment in ('SANDBOX','LIVE')")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BankHubConnection extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    @ColumnDefault("0")
    private long version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_bank_hub_connection_clan"))
    private Clan clan;

    @Column(nullable = false, length = 16, updatable = false)
    private String environment;

    @Column(name = "company_id", length = 128)
    private String companyId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "authorized_by_id", foreignKey = @ForeignKey(name = "fk_bank_hub_connection_actor"))
    private User authorizedBy;

    @Column(name = "request_id", length = 36)
    private String requestId;

    @Column(name = "link_token_xid", length = 128)
    private String linkTokenXid;

    @Column(name = "link_purpose", length = 32)
    private String linkPurpose;

    @Column(name = "pending_account_id", length = 128)
    private String pendingAccountId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pending_actor_id", foreignKey = @ForeignKey(name = "fk_bank_hub_pending_actor"))
    private User pendingActor;

    @Column(name = "link_started_at")
    private Instant linkStartedAt;

    @Column(name = "link_expires_at")
    private Instant linkExpiresAt;
}
