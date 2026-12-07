package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.DonationNotice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DonationNoticeRepository extends JpaRepository<DonationNotice, Long>, DonationNoticeReadRepository {
}
