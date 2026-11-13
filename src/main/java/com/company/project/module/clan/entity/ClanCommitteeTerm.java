package com.company.project.module.clan.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.enums.ClanTermStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "clan_committee_terms")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClanCommitteeTerm extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false)
    private Clan clan;

    @Column(nullable = false)
    private String termName;

    private LocalDate termStartDate;

    private LocalDate termEndDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    @Builder.Default
    private ClanTermStatus status = ClanTermStatus.PAST;

    private String description;

    @Builder.Default
    @OneToMany(mappedBy = "term", fetch = FetchType.LAZY)
    private List<ClanCommitteeMembership> memberships = new ArrayList<>();

    public boolean isCurrent() {
        return ClanTermStatus.CURRENT.equals(this.status);
    }
}
