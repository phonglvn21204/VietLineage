package com.company.project.module.moderation.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.moderation.enums.ReportActorKind;
import com.company.project.module.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
import lombok.Setter;

@Entity
@Table(name = "report_context_actors", uniqueConstraints = @UniqueConstraint(
        name = "uk_report_context_actor", columnNames = {"history_id", "actor_id", "actor_kind"}))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReportContextActor extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "history_id", nullable = false, foreignKey = @ForeignKey(name = "fk_report_context_history"))
    private ReportHistory history;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id", nullable = false, foreignKey = @ForeignKey(name = "fk_report_context_actor"))
    private User actor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ReportActorKind actorKind;

    @Column(length = 64)
    private String sourceKind;

    private Long sourceId;
    private Long sourceVersion;

    @Column(length = 64)
    private String policyVersion;
}
