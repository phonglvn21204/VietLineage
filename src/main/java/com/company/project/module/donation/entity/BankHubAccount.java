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

@Entity
@Table(name = "donation_bank_hub_accounts", uniqueConstraints = {
        @UniqueConstraint(name = "uk_bank_hub_account_provider", columnNames = {"environment", "provider_account_id"}),
        @UniqueConstraint(name = "uk_bank_hub_account_fund", columnNames = "fund_account_id")
})
@Check(name = "ck_bank_hub_account", constraints = "version >= 0 and last_event_at >= 0 "
        + "and environment in ('SANDBOX','LIVE') and state in ('ACTIVE','INACTIVE','UNLINKED','SUSPENDED')")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BankHubAccount extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    @ColumnDefault("0")
    private long version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "connection_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_bank_hub_account_connection"))
    private BankHubConnection connection;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_bank_hub_account_clan"))
    private Clan clan;

    @Column(nullable = false, length = 16, updatable = false)
    private String environment;

    @Column(name = "provider_account_id", nullable = false, length = 128, updatable = false)
    private String providerAccountId;

    @Column(name = "bank_code", nullable = false, length = 64, updatable = false)
    private String bankCode;

    @Column(name = "account_number", nullable = false, length = 64, updatable = false)
    private String accountNumber;

    @Column(name = "holder_name", nullable = false, updatable = false)
    private String holderName;

    @Column(name = "qr_account_number", length = 128)
    private String qrAccountNumber;

    @Column(name = "qr_holder_name")
    private String qrHolderName;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fund_account_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_bank_hub_account_fund"))
    private FundAccount fundAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "authorized_by_id", foreignKey = @ForeignKey(name = "fk_bank_hub_account_actor"))
    private User authorizedBy;

    @Column(nullable = false, length = 32)
    private String state;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "last_event_at", nullable = false)
    @ColumnDefault("0")
    private long lastEventAt;
}
