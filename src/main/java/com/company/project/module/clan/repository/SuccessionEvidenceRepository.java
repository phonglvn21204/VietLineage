package com.company.project.module.clan.repository;

import com.company.project.module.clan.entity.SuccessionEvidence;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface SuccessionEvidenceRepository extends JpaRepository<SuccessionEvidence, Long> {
    Optional<SuccessionEvidence> findByIdAndRequestId(Long id, Long requestId);
    List<SuccessionEvidence> findByRequestIdOrderById(Long requestId);
}
