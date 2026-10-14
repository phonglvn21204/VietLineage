package com.company.project.module.website.repository;

import com.company.project.module.website.entity.AccessCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface AccessCodeRepository extends JpaRepository<AccessCode, Long> {
    Page<AccessCode> findByWebsiteIdOrderByIdDesc(Long websiteId, Pageable page);

    @Query(value = "select id from access_codes where website_id=:websiteId and id=:id for update", nativeQuery = true)
    Optional<Long> lockId(@Param("websiteId") Long websiteId, @Param("id") Long id);

    @Query(value = "select id from access_codes where website_id=:websiteId and code_digest=:digest for update", nativeQuery = true)
    Optional<Long> lockDigest(@Param("websiteId") Long websiteId, @Param("digest") String digest);
}
