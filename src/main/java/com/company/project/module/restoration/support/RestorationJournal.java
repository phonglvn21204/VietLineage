package com.company.project.module.restoration.support;

import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.restoration.entity.RestorationRequest;
import com.company.project.module.restoration.entity.RestorationTransition;
import com.company.project.module.restoration.repository.RestorationRequestRepository;
import com.company.project.module.restoration.repository.RestorationTransitionRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class RestorationJournal {
    private final RestorationRequestRepository requests;
    private final RestorationTransitionRepository transitions;
    private final AuditLogService audit;

    /** Read under the same request/clan lock as the transition that spends this retry budget. */
    @Transactional(propagation = Propagation.MANDATORY)
    public long count(Long requestId, String reason) {
        return transitions.countByRequestIdAndReasonCode(requestId, reason);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void append(RestorationRequest row, Long actor, String reason) {
        requests.flush();
        RestorationTransition transition = new RestorationTransition();
        transition.setRequestId(row.getId());
        transition.setActorId(actor);
        transition.setVersion(row.getVersion());
        transition.setStatus(row.getStatus());
        transition.setQuotaState(row.getQuotaState());
        transition.setReasonCode(reason);
        transition.setRecordedAt(Instant.now());
        transitions.saveAndFlush(transition);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("version", row.getVersion());
        metadata.put("state", row.getStatus().name());
        metadata.put("quota", row.getQuotaState().name());
        if (row.getSubscriptionPeriodId() != null) {
            metadata.put("periodId", row.getSubscriptionPeriodId());
        }
        audit.append(new AuditEntry(actor, "RESTORATION_" + reason, "RESTORATION_REQUEST", row.getId(), metadata));
    }
}
