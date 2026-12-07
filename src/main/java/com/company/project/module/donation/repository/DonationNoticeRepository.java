package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.DonationNotice;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface DonationNoticeRepository extends JpaRepository<DonationNotice, Long> {
    String FINANCIAL_VISIBLE = "d.recordOrigin=com.company.project.module.donation.enums.DonationRecordOrigin.MVP_RECORDED "
            + "and ((n.ownerOnly=true and o.id=:caller) "
            + "or (n.ownerOnly=false and dd.id=:caller))";
    // Match the member-facing campaign read policy, including current event privacy.
    String CAMPAIGN_VISIBLE = "cp.id is not null and co.id is not null "
            + "and cp.status in (com.company.project.module.donation.enums.DonationCampaignStatus.OPEN,"
            + "com.company.project.module.donation.enums.DonationCampaignStatus.CLOSED,"
            + "com.company.project.module.donation.enums.DonationCampaignStatus.CANCELLED) "
            + "and (co.id=:caller or exists (select m.id from ClanMembership m "
            + "where m.clan.id=cc.id and m.user.id=:caller "
            + "and m.status=com.company.project.module.clan.enums.MembershipStatus.ACTIVE)) "
            + "and (ce.id is null or (ec.id=cc.id and ce.status in "
            + "(com.company.project.module.event.enums.EventStatus.PUBLISHED,"
            + "com.company.project.module.event.enums.EventStatus.CANCELLED) "
            + "and (cm.id is null or (tc.id=cc.id and cm.erasurePending=false "
            + "and cm.directIdentifiersRemoved=false and cm.archived=false and cm.mergedInto is null "
            + "and cm.visibility=com.company.project.module.familytree.enums.GenealogyVisibility.MEMBERS_ONLY)) "
            + "and (loc.id is null or (lc.id=cc.id and loc.visibility in "
            + "(com.company.project.module.location.enums.LocationVisibility.PUBLIC,"
            + "com.company.project.module.location.enums.LocationVisibility.MEMBERS_ONLY)))))";
    String VISIBLE = "n.recipient.id=:caller and n.notification.user.id=:caller "
            + "and ((" + FINANCIAL_VISIBLE + ") or (" + CAMPAIGN_VISIBLE + "))";
    String SCOPE = " left join n.donation d left join d.donor dd left join d.clan c left join c.owner o "
            + "left join n.campaign cp left join cp.clan cc left join cc.owner co "
            + "left join cp.event ce left join ce.clan ec left join ce.relatedMember cm "
            + "left join cm.familyTree ct left join ct.clan tc left join ce.location loc left join loc.clan lc ";

    @Query(value = "select n from DonationNotice n join fetch n.notification" + SCOPE + "where " + VISIBLE
            + " order by n.notification.createdAt desc, n.id desc",
            countQuery = "select count(n) from DonationNotice n" + SCOPE + "where " + VISIBLE)
    Page<DonationNotice> inbox(@Param("caller") Long caller, Pageable page);

    @Query("select count(n) from DonationNotice n" + SCOPE + "where " + VISIBLE
            + " and n.notification.status=com.company.project.module.notification.enums.NotificationStatus.SENT")
    long unread(@Param("caller") Long caller);

    @Query("select coalesce(c.id,cc.id) from DonationNotice n" + SCOPE + "where " + VISIBLE + " and n.notification.id=:id")
    Optional<Long> visibleClan(@Param("caller") Long caller, @Param("id") Long id);

    @Query("select n from DonationNotice n join fetch n.notification" + SCOPE + "where " + VISIBLE + " and n.notification.id=:id")
    Optional<DonationNotice> visible(@Param("caller") Long caller, @Param("id") Long id);
}
