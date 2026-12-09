package com.company.project.module.clan.support;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.SuccessionRequest;
import com.company.project.module.clan.repository.SuccessionPlanRepository;
import com.company.project.module.clan.repository.SuccessionRequestRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SuccessionRequests {
    private final SuccessionAccess access;
    private final SuccessionRequestRepository requests;
    private final SuccessionPlanRepository plans;
    private final ClanAuthorization caller;
    private final EntityManager em;

    public SuccessionRequest find(Long clanId, Long requestId, boolean write) {
        access.clan(clanId, write);
        if (write) {
            access.member(clanId, caller.callerId(), true);
        }
        SuccessionRequest request = requests.findByIdAndClanId(requestId, clanId)
                .orElseThrow(() -> new ResourceNotFoundException("Succession request", requestId));
        if (write) {
            em.refresh(request, LockModeType.PESSIMISTIC_WRITE);
        }
        return request;
    }

    public boolean details(SuccessionRequest request) {
        Long actor = caller.callerId();
        Clan clan = access.clan(request.getClanId(), false);
        return actor.equals(request.getRequesterUserId()) || actor.equals(request.getCandidateUserId())
                || actor.equals(request.getHolderUserId()) || actor.equals(clan.getOwner().getId())
                || access.council(request.getClanId()).userIds().contains(actor);
    }

    public boolean current(SuccessionRequest request, Clan clan) {
        if (!Objects.equals(request.getOwnerUserId(), clan.getOwner().getId())
                || request.getOwnerVersion() != clan.getOwnershipVersion()) {
            return false;
        }
        try {
            if (!Objects.equals(request.getHolderUserId(), access.holder(clan, request.getBranchId()))
                    || request.getHolderVersion() != access.holderVersion(clan, request.getBranchId())) {
                return false;
            }
        } catch (BusinessException unavailable) {
            return false;
        }
        if (request.getPlanId() == null) {
            return true;
        }
        return plans.findById(request.getPlanId()).filter(plan -> !plan.isRevoked()
                        && plan.getVersion() == request.getPlanVersion()
                        && Objects.equals(plan.getHolderUserId(), request.getHolderUserId())
                        && plan.getHolderVersion() == request.getHolderVersion()
                        && (Objects.equals(plan.getPrimaryUserId(), request.getCandidateUserId())
                            && Objects.equals(plan.getPrimaryAcceptedRevision(), plan.getRevision())
                            || Objects.equals(plan.getBackupUserId(), request.getCandidateUserId())
                            && Objects.equals(plan.getBackupAcceptedRevision(), plan.getRevision())))
                .isPresent();
    }

    public static void mutable(SuccessionRequest request) {
        if (!Set.of("UNDER_REVIEW", "OBJECTION_WINDOW", "DISPUTED").contains(request.getStatus())) {
            conflict("SUCCESSION_TERMINAL");
        }
    }

    public static void version(SuccessionRequest request, long expected) {
        if (request.getVersion() != expected) {
            conflict("VERSION_CONFLICT");
        }
    }

    public static void changed(SuccessionRequest request) {
        request.setRevision(request.getRevision() + 1);
        request.setCandidateAcceptedRevision(null);
        request.setWindowEndsAt(null);
        request.setWindowCouncilKey(null);
        if (!"DISPUTED".equals(request.getStatus())) {
            request.setStatus("UNDER_REVIEW");
        }
    }

    public static void conflict(String code) {
        throw new BusinessException(code, "Succession operation conflicts with its current state", HttpStatus.CONFLICT);
    }
}
