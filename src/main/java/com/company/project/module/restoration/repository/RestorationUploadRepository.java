package com.company.project.module.restoration.repository;

import com.company.project.module.restoration.entity.RestorationUpload;
import com.company.project.module.restoration.enums.RestorationUploadStatus;
import java.time.Instant;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RestorationUploadRepository extends JpaRepository<RestorationUpload, Long> {
    long countByClanIdAndUploaderIdAndStatusInAndExpiresAtAfter(Long clanId, Long uploaderId,
            Collection<RestorationUploadStatus> statuses, Instant at);
}
