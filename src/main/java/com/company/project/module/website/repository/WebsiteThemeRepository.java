package com.company.project.module.website.repository;

import com.company.project.module.website.entity.WebsiteTheme;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WebsiteThemeRepository extends JpaRepository<WebsiteTheme, Long> {
    Optional<WebsiteTheme> findByCode(String code);

    boolean existsByCode(String code);

    Page<WebsiteTheme> findByActiveTrue(Pageable pageable);

    @Query(value = "select id from website_themes where code=:code for update", nativeQuery = true)
    Optional<Long> lockCode(@Param("code") String code);

    @Query(value = "select id from website_themes where id=:id for update", nativeQuery = true)
    Optional<Long> lockId(@Param("id") Long id);
}
