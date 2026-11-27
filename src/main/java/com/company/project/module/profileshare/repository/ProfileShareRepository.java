package com.company.project.module.profileshare.repository;

import com.company.project.module.profileshare.entity.ProfileShare;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface ProfileShareRepository extends JpaRepository<ProfileShare, Long> {
    Optional<ProfileShare> findByMemberId(Long memberId);
    Optional<ProfileShare> findByUserId(Long userId);
    Optional<ProfileShare> findByTokenHash(String tokenHash);
}
