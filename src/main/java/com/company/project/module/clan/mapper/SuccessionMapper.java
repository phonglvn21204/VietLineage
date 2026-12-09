package com.company.project.module.clan.mapper;

import com.company.project.module.clan.dto.response.SuccessionPlanResponse;
import com.company.project.module.clan.dto.response.SuccessionRequestResponse;
import com.company.project.module.clan.entity.SuccessionEvidence;
import com.company.project.module.clan.entity.SuccessionPlan;
import com.company.project.module.clan.entity.SuccessionRequest;
import com.company.project.module.clan.entity.SuccessionStatement;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

@Component
public class SuccessionMapper {
    public SuccessionPlanResponse plan(SuccessionPlan plan) {
        return new SuccessionPlanResponse(plan.getId(), plan.getVersion(), plan.getRevision(), plan.getClanId(),
                plan.getBranchId(), plan.getHolderUserId(), plan.getPrimaryUserId(), plan.getBackupUserId(),
                Objects.equals(plan.getPrimaryAcceptedRevision(), plan.getRevision()),
                Objects.equals(plan.getBackupAcceptedRevision(), plan.getRevision()), plan.isRevoked(), 2, 14);
    }

    public SuccessionRequestResponse request(SuccessionRequest row, int confirmations, boolean current, boolean full,
            Long callerId, List<SuccessionEvidence> evidence, List<SuccessionStatement> statements) {
        return new SuccessionRequestResponse(row.getId(), row.getVersion(), row.getRevision(), row.getClanId(), row.getBranchId(),
                row.getHolderUserId(), row.getCandidateUserId(), row.getRequesterUserId(), row.getPlanId(), row.isBackupCandidate(),
                row.getStatus(), full ? row.getTriggerType() : null, full ? row.getDescription() : null,
                Objects.equals(row.getCandidateAcceptedRevision(), row.getRevision()), confirmations, 2, 14,
                row.getWindowEndsAt(), row.getCompletedAt(), current,
                evidence.stream().filter(e -> full || e.getUploaderUserId().equals(callerId))
                        .map(e -> new SuccessionRequestResponse.Evidence(e.getId(), e.getUploaderUserId(),
                                e.getContentType(), e.getSizeBytes(), e.getState())).toList(),
                full ? statements.stream().map(s -> new SuccessionRequestResponse.Statement(s.getId(), s.getRevision(),
                        s.getActorUserId(), s.getKind(), s.getReason(), s.getCreatedAt())).toList() : List.of());
    }
}
