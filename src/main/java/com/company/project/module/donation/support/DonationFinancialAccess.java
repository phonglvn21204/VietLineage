package com.company.project.module.donation.support;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.enums.DonationFinancialAction;
import com.company.project.module.donation.enums.DonationRecordOrigin;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.repository.DonationRepository;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DonationFinancialAccess {
    private final DonationRepository donations;
    private final DonationAuthorization auth;
    private final EntityManager em;

    public Donation visible(Long id, User caller) {
        DonationAuthorization.requireId(id);
        scope(id);
        return donations.visible(id, caller.getId()).orElseThrow(DonationAuthorization::notFound);
    }

    public Donation lock(Long id, User caller, DonationFinancialAction action) {
        DonationAuthorization.requireId(id);
        scope(id);
        boolean donorOnly = switch (action) {
            case REQUEST_REFUND, WITHDRAW_REFUND, AMOUNT_CONSENT, DISPOSITION -> true;
            default -> false;
        };
        var found = action == DonationFinancialAction.OPEN_ISSUE ? donations.lockVisible(id, caller.getId())
                : donorOnly ? donations.lockDonor(id, caller.getId()) : donations.lockOwner(id, caller.getId());
        found.orElseThrow(() -> new AccessDeniedException("Donation operation is unavailable for this account"));
        Donation d = donations.findById(id).orElseThrow(DonationAuthorization::notFound);
        em.refresh(d);
        if (d.getRecordOrigin() != DonationRecordOrigin.MVP_RECORDED) {
            throw DonationException.stateConflict();
        }
        return d;
    }

    private void scope(Long id) {
        Long clanId = em.createQuery("select d.clan.id from Donation d where d.id=:id", Long.class)
                .setParameter("id", id).getResultStream().findFirst().orElseThrow(DonationAuthorization::notFound);
        auth.scope(clanId);
    }

    public Donation lockProof(Long id, User caller, boolean owner) {
        return lock(id, caller, owner ? DonationFinancialAction.REVIEW : DonationFinancialAction.REQUEST_REFUND);
    }

    public void requireOwner(Donation d, User caller) {
        auth.owner(caller, d.getClan().getId());
    }

    public static void version(Donation d, long expected) {
        if (d.getVersion() != expected) {
            throw DonationException.versionConflict();
        }
    }
}
