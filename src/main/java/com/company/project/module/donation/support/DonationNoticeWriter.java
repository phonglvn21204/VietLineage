package com.company.project.module.donation.support;

import com.company.project.common.time.BusinessTime;

import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.entity.DonationFinancialEntry;
import com.company.project.module.donation.entity.DonationNotice;
import com.company.project.module.donation.enums.DonationRecordOrigin;
import com.company.project.module.donation.repository.DonationNoticeRepository;
import com.company.project.module.donation.repository.DonationCampaignRepository;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.notification.entity.Notification;
import com.company.project.module.notification.entity.NotificationDelivery;
import com.company.project.module.notification.enums.NotificationChannel;
import com.company.project.module.notification.enums.NotificationStatus;
import com.company.project.module.notification.repository.NotificationDeliveryRepository;
import com.company.project.module.notification.repository.NotificationRepository;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class DonationNoticeWriter {
    private static final int CANCELLATION_BATCH_SIZE = 100;
    private static final Set<String> TO_OWNER = Set.of("CREATE_DONATION", "REQUEST_REFUND", "WITHDRAW_REFUND",
            "AMOUNT_CONSENT", "DISPOSITION", "REFUND_CHOICE");
    private final NotificationRepository notifications;
    private final NotificationDeliveryRepository deliveries;
    private final DonationNoticeRepository notices;
    private final EntityManager em;
    private final DonationCampaignRepository campaigns;

    @Transactional(propagation = Propagation.MANDATORY)
    public void opened(DonationCampaign campaign) {
        Long clanId = campaign.getClan().getId();
        if (campaigns.findVisibleById(clanId, campaign.getId(), false).isEmpty()) {
            return;
        }
        var recipients = em.createQuery("select m.user.id from ClanMembership m where m.clan.id=:clan "
                + "and m.status=:membership and m.user.status=:active and m.user.id<>:owner order by m.user.id", Long.class)
                .setParameter("clan", clanId).setParameter("membership", MembershipStatus.ACTIVE)
                .setParameter("active", UserStatus.ACTIVE).setParameter("owner", campaign.getClan().getOwner().getId())
                .getResultList();
        for (Long id : recipients) {
            User recipient = em.getReference(User.class, id);
            Notification notification = notifications.saveAndFlush(Notification.builder().user(recipient)
                    .type("DONATION_UPDATE").title("New donation campaign")
                    .content("A donation campaign has been published.").status(NotificationStatus.SENT).build());
            deliveries.saveAndFlush(NotificationDelivery.builder().notification(notification).channel(NotificationChannel.IN_APP)
                    .status(NotificationStatus.SENT).sentAt(BusinessTime.nowUtc()).build());
            notices.saveAndFlush(DonationNotice.builder().campaign(campaign).recipient(recipient).notification(notification)
                    .sourceKey("OPEN:" + campaign.getId()).kind("CAMPAIGN_OPENED").ownerOnly(false).build());
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void financial(DonationFinancialEntry entry) {
        Donation d = entry.getDonation();
        boolean ownerOnly = TO_OWNER.contains(entry.getKind()) || "OPEN_ISSUE".equals(entry.getKind())
                && (d.getClan().getOwner() == null || entry.getActor() == null
                        || !entry.getActor().getId().equals(d.getClan().getOwner().getId()));
        User recipient = ownerOnly ? d.getClan().getOwner() : d.getDonor();
        if (recipient == null) {
            return;
        }
        if (recipient.getId().equals(d.getDonor().getId())) {
            ownerOnly = false;
        }
        write(d, entry, recipient, ownerOnly, "ENTRY:" + entry.getId(), entry.getKind(), true);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void refundReceipt(DonationFinancialEntry transfer, Long eventId, String state, boolean donorAction) {
        Donation d = transfer.getDonation();
        User recipient = donorAction ? d.getClan().getOwner() : d.getDonor();
        if (recipient == null) {
            return;
        }
        boolean ownerOnly = donorAction && !recipient.getId().equals(d.getDonor().getId());
        write(d, null, recipient, ownerOnly, "REFUND_RECEIPT:" + eventId + ":" + transfer.getRefundRequest().getId(), "REFUND_" + state, true);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void cancelled(DonationCampaign campaign) {
        // One notice per donor, even if they declared several contributions in this campaign.
        var ids = em.createQuery("select min(d.id) from Donation d where d.campaign.id=:campaign "
                + "and d.recordOrigin=:origin group by d.donor.id order by min(d.id)", Long.class)
                .setParameter("campaign", campaign.getId()).setParameter("origin", DonationRecordOrigin.MVP_RECORDED)
                .getResultList();
        for (int offset = 0; offset < ids.size(); offset += CANCELLATION_BATCH_SIZE) {
            List<Long> batch = ids.subList(offset, Math.min(offset + CANCELLATION_BATCH_SIZE, ids.size()));
            List<Donation> donations = em.createQuery("select d from Donation d join fetch d.donor "
                    + "where d.id in :ids order by d.id", Donation.class).setParameter("ids", batch).getResultList();
            List<WrittenNotice> written = new ArrayList<>(donations.size());
            for (Donation d : donations) {
                written.add(write(d, null, d.getDonor(), false, "CANCEL:" + campaign.getId() + ":" + campaign.getVersion(),
                        "CAMPAIGN_CANCELLED", false));
            }
            // Flush each bounded group, but never commit it separately from the campaign transition.
            em.flush();
            for (WrittenNotice notice : written) {
                em.detach(notice.notification());
                em.detach(notice.delivery());
                em.detach(notice.binding());
            }
            for (Donation d : donations) {
                User donor = d.getDonor();
                em.detach(d);
                if (campaign.getClan().getOwner() == null || !donor.getId().equals(campaign.getClan().getOwner().getId())) {
                    em.detach(donor);
                }
            }
        }
    }

    private WrittenNotice write(Donation d, DonationFinancialEntry entry, User recipient, boolean ownerOnly,
            String source, String kind, boolean flushImmediately) {
        Notification notification = Notification.builder().user(recipient)
                .type("DONATION_UPDATE").title("Donation update")
                .content("Review the recorded update in your private donation history.").status(NotificationStatus.SENT).build();
        notification = flushImmediately ? notifications.saveAndFlush(notification) : notifications.save(notification);
        NotificationDelivery delivery = NotificationDelivery.builder().notification(notification).channel(NotificationChannel.IN_APP)
                .status(NotificationStatus.SENT).sentAt(BusinessTime.nowUtc()).build();
        delivery = flushImmediately ? deliveries.saveAndFlush(delivery) : deliveries.save(delivery);
        DonationNotice binding = DonationNotice.builder().donation(d).entry(entry).recipient(recipient).notification(notification)
                .sourceKey(source).kind(kind).ownerOnly(ownerOnly).build();
        binding = flushImmediately ? notices.saveAndFlush(binding) : notices.save(binding);
        return new WrittenNotice(notification, delivery, binding);
    }

    private record WrittenNotice(Notification notification, NotificationDelivery delivery, DonationNotice binding) {
    }
}
