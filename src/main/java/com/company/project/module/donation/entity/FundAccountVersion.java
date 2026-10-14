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
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.Immutable;

@Entity
@Table(name = "fund_account_versions", uniqueConstraints = {
        @UniqueConstraint(name = "uk_fund_account_version", columnNames = {"fund_account_id", "config_version"}),
        @UniqueConstraint(name = "uk_fund_account_version_scope", columnNames = {"id", "clan_id"})
})
@Check(name = "ck_fund_account_snapshot", constraints = "config_version >= 0 and length(trim(holder_name)) > 0")
@Immutable
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FundAccountVersion extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fund_account_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_fund_version_account"))
    private FundAccount fundAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_fund_version_clan"))
    private Clan clan;

    @Column(name = "config_version", nullable = false, updatable = false)
    private long configVersion;

    @Column(name = "holder_name", nullable = false, updatable = false)
    private String holderName;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recorded_by_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_fund_version_actor"))
    private User recordedBy;
}
