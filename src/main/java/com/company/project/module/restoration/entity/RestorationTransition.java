package com.company.project.module.restoration.entity;

import com.company.project.module.restoration.enums.RestorationQuotaState;
import com.company.project.module.restoration.enums.RestorationStatus;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "restoration_request_transitions")
@Getter
@Setter
public class RestorationTransition {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long requestId;
    private Long actorId;
    private long version;
    @Enumerated(EnumType.STRING)
    private RestorationStatus status;
    @Enumerated(EnumType.STRING)
    private RestorationQuotaState quotaState;
    private String reasonCode;
    private Instant recordedAt;
}
