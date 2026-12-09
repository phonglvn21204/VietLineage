package com.company.project.module.clan.repository;

import com.company.project.module.clan.entity.SuccessionNotice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface SuccessionNoticeRepository extends JpaRepository<SuccessionNotice, Long> {
    Page<SuccessionNotice> findByRecipientUserIdAndClanId(Long userId, Long clanId, Pageable pageable);
}
