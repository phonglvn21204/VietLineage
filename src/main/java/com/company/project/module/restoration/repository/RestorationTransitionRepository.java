package com.company.project.module.restoration.repository;
import com.company.project.module.restoration.entity.RestorationTransition;
import org.springframework.data.jpa.repository.JpaRepository;
public interface RestorationTransitionRepository extends JpaRepository<RestorationTransition, Long> {
    long countByRequestIdAndReasonCode(Long requestId, String reasonCode);
}
