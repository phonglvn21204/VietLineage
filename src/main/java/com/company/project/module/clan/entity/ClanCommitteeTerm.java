package com.company.project.module.clan.entity;

import com.company.project.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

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

    private String description;

    @Builder.Default
    @OneToMany(mappedBy = "term", fetch = FetchType.LAZY)
    private List<ClanCommitteeMembership> memberships = new ArrayList<>();
}

