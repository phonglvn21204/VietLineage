package com.company.project.module.donation.entity;

import com.company.project.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.Immutable;

@Entity
@Table(name = "fund_account_identities", uniqueConstraints = @UniqueConstraint(
        name = "uk_fund_account_identity", columnNames = {"bank_source", "account_number"}))
@Check(name = "ck_fund_account_identity", constraints =
        "length(trim(bank_source)) > 0 and length(trim(account_number)) > 0")
@Immutable
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FundAccountIdentity extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "bank_source", nullable = false, length = 64, updatable = false)
    private String bankSource;

    @Column(name = "account_number", nullable = false, length = 64, updatable = false)
    private String accountNumber;
}
