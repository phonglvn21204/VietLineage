package com.company.project.module.website.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.Instant;

@Entity
@Table(name = "website_access_budgets")
@Getter
@Setter
@NoArgsConstructor
public class WebsiteAccessBudget {
    @Id
    private Integer id;
    private Instant windowStart;
    @Column(nullable = false)
    private int attempts;
}
