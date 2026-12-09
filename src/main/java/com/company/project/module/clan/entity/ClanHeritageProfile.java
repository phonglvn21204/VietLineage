package com.company.project.module.clan.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.GenealogyDate;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "clan_heritage_profiles")
@Getter
@Setter
public class ClanHeritageProfile extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false, unique = true,
            foreignKey = @ForeignKey(name = "fk_heritage_clan"))
    private Clan clan;
    @Version
    private long version;
    private boolean configured;
    @Column(columnDefinition = "text")
    private String originHistory;
    @Column(length = 500)
    private String ancestralHomeland;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "founder_member_id", foreignKey = @ForeignKey(name = "fk_heritage_founder"))
    private FamilyMember founderMember;
    @Column(length = 2000)
    private String founderNote;
    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "calendar", column = @Column(name = "anniversary_calendar")),
        @AttributeOverride(name = "precision", column = @Column(name = "anniversary_precision")),
        @AttributeOverride(name = "qualifier", column = @Column(name = "anniversary_qualifier")),
        @AttributeOverride(name = "year", column = @Column(name = "anniversary_year")),
        @AttributeOverride(name = "month", column = @Column(name = "anniversary_month")),
        @AttributeOverride(name = "day", column = @Column(name = "anniversary_day")),
        @AttributeOverride(name = "leapMonth", column = @Column(name = "anniversary_leap_month")),
        @AttributeOverride(name = "rangeStart", column = @Column(name = "anniversary_range_start")),
        @AttributeOverride(name = "rangeEnd", column = @Column(name = "anniversary_range_end")),
        @AttributeOverride(name = "rawText", column = @Column(name = "anniversary_raw_text"))
    })
    private GenealogyDate ancestralAnniversary;
    @Column(length = 2000)
    private String sourceNote;
}
