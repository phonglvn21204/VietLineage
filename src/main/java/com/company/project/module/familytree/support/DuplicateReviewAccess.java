package com.company.project.module.familytree.support;

import com.company.project.common.exception.UnauthorizedException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DuplicateReviewAccess {
    private final ClanAuthorization caller;
    private final FamilyTreeAuthorization authorization;
    private final EntityManager em;

    public FamilyTree read(Long treeId) {
        caller.caller();
        var tree = authorization.readTree(treeId);
        authorization.requireWrite(tree.getClan());
        return tree;
    }

    public FamilyTree write(Long treeId) {
        long userId = caller.callerId();
        em.createQuery("select u.id from User u where u.id=:id", Long.class).setParameter("id", userId)
                .setLockMode(LockModeType.PESSIMISTIC_READ).getResultStream().findFirst()
                .orElseThrow(() -> new UnauthorizedException("Active user required"));
        User user = em.find(User.class, userId);
        em.refresh(user);
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new UnauthorizedException("Active user required");
        }
        var tree = authorization.readTree(treeId);
        Long clanId = tree.getClan().getId();
        em.createQuery("select c.id from Clan c where c.id=:id", Long.class).setParameter("id", clanId)
                .setLockMode(LockModeType.PESSIMISTIC_READ).getSingleResult();
        Clan clan = em.find(Clan.class, clanId);
        em.refresh(clan);
        authorization.requireWrite(clan);
        em.createQuery("select t.id from FamilyTree t where t.id=:id", Long.class).setParameter("id", treeId)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getSingleResult();
        em.refresh(tree);
        if (!tree.getClan().getId().equals(clanId)) {
            throw new GenealogyException("VERSION_CONFLICT", "Tree scope changed", HttpStatus.CONFLICT);
        }
        return tree;
    }
}

