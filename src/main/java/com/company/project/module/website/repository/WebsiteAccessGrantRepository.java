package com.company.project.module.website.repository;

import com.company.project.module.website.entity.WebsiteAccessGrant;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WebsiteAccessGrantRepository extends JpaRepository<WebsiteAccessGrant, Long> {
}
