package com.company.project.module.restoration.support;

import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.restoration.entity.RestorationRequest;
import com.company.project.module.restoration.entity.RestorationTransition;
import com.company.project.module.restoration.repository.RestorationRequestRepository;
import com.company.project.module.restoration.repository.RestorationTransitionRepository;
import java.time.Instant;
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
        audit.append(new AuditEntry(actor, "RESTORATION_" + reason, "RESTORATION_REQUEST", row.getId(),
                Map.of("version", row.getVersion(), "state", row.getStatus().name(),
                        "quota", row.getQuotaState().name(), "periodId", row.getSubscriptionPeriodId())));
    }
}
