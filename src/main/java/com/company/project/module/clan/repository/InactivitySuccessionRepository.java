package com.company.project.module.clan.repository;

import com.company.project.module.clan.entity.InactivitySuccession;
import java.util.List;
import java.util.Collection;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InactivitySuccessionRepository extends JpaRepository<InactivitySuccession, Long> {
    @Query("select p.clanId from InactivitySuccession p where p.clanId > :after and p.status in :statuses order by p.clanId")
    List<Long> scan(@Param("after") Long after, @Param("statuses") Collection<String> statuses, Pageable page);
}
