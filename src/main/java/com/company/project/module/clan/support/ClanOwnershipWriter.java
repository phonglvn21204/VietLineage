package com.company.project.module.clan.support;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Called only after the use case authorizes its actor and locks the clan row. */
@Component
@RequiredArgsConstructor
public class ClanOwnershipWriter {
    private final UserRepository users;
    private final ClanMembershipRepository memberships;
    private final ClanRoleRepository roles;
    private final AuditLogService audit;
    private final EntityManager em;

    @Transactional(propagation = Propagation.MANDATORY)
    public void transfer(Clan clan, Long targetId, Long actorId, Long completingRequestId) {
        Long previous = clan.getOwner().getId();
        if (previous.equals(targetId)) {
            throw new BusinessException("CLAN_OWNER_SAME_USER", "Cannot transfer ownership to the current owner", HttpStatus.BAD_REQUEST);
        }
        User target = users.findById(targetId).orElseThrow(() -> new ResourceNotFoundException("User", targetId));
        em.refresh(target, LockModeType.PESSIMISTIC_READ);
        if (target.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessException("NEW_OWNER_NOT_ACTIVE", "New owner must be active", HttpStatus.BAD_REQUEST);
        }
        ClanMembership next = memberships.findByUserIdAndClanId(targetId, clan.getId())
                .filter(m -> m.getStatus() == MembershipStatus.ACTIVE)
                .orElseThrow(() -> new BusinessException("NEW_OWNER_NOT_CLAN_MEMBER", "New owner must be an active clan member", HttpStatus.BAD_REQUEST));
        em.refresh(next, LockModeType.PESSIMISTIC_WRITE);
        if (next.getStatus() != MembershipStatus.ACTIVE) {
            throw new BusinessException("NEW_OWNER_NOT_CLAN_MEMBER", "New owner must be an active clan member", HttpStatus.BAD_REQUEST);
        }
        ClanRole administrator = role(clan, ClanRoleType.CLAN_ADMINISTRATOR);
        ClanRole member = role(clan, ClanRoleType.CLAN_MEMBER);
        for (ClanMembership row : em.createQuery("select m from ClanMembership m where m.clan.id=:clan", ClanMembership.class)
                .setParameter("clan", clan.getId()).getResultList()) {
            if (row.getUser().getId().equals(previous)
                    || !row.getUser().getId().equals(targetId) && row.getRole() != null
                    && row.getRole().getCode() == ClanRoleType.CLAN_ADMINISTRATOR) {
                row.setRole(member);
            }
        }
        if (!memberships.existsByUserIdAndClanId(previous, clan.getId())) {
            memberships.save(ClanMembership.builder().clan(clan).user(clan.getOwner()).role(member)
                    .status(MembershipStatus.ACTIVE).joinedAt(LocalDateTime.now()).build());
        }
        next.setRole(administrator);
        clan.setOwner(target);
        clan.setOwnershipVersion(clan.getOwnershipVersion() + 1);
        em.flush();
        em.createQuery("update SuccessionRequest r set r.status='INVALIDATED', r.version=r.version+1 "
                        + "where r.clanId=:clan and r.status in ('UNDER_REVIEW','OBJECTION_WINDOW','DISPUTED') "
                        + "and (:request is null or r.id<>:request)")
                .setParameter("clan", clan.getId()).setParameter("request", completingRequestId).executeUpdate();
        em.createQuery("update SuccessionPlan p set p.revoked=true, p.version=p.version+1 "
                        + "where p.clanId=:clan and p.branchId is null and p.revoked=false")
                .setParameter("clan", clan.getId()).executeUpdate();
        audit.append(new AuditEntry(actorId, "CLAN_OWNERSHIP_TRANSFER", "CLAN", clan.getId(),
                Map.of("previousOwnerId", previous, "newOwnerId", targetId,
                        "ownershipVersion", clan.getOwnershipVersion(), "recovery", completingRequestId != null)));
    }

    private ClanRole role(Clan clan, ClanRoleType code) {
        return roles.findByClanIdAndCode(clan.getId(), code).orElseGet(() -> roles.save(
                ClanRole.builder().clan(clan).code(code).name(code.name()).build()));
    }
}
