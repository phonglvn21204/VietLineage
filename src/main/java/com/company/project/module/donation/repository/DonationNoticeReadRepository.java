package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.DonationNotice;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface DonationNoticeReadRepository {
    Page<DonationNotice> inbox(Long caller, Pageable page);
    long unread(Long caller);
    Optional<Long> visibleClan(Long caller, Long id);
    Optional<DonationNotice> visible(Long caller, Long id);
}
