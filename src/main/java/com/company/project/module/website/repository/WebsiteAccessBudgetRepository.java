package com.company.project.module.website.repository;

import com.company.project.module.website.entity.WebsiteAccessBudget;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface WebsiteAccessBudgetRepository extends JpaRepository<WebsiteAccessBudget, Integer> {
    @Query(value = "select id from website_access_budgets where id=:id for update", nativeQuery = true)
    Optional<Integer> lockId(@Param("id") int id);
}
