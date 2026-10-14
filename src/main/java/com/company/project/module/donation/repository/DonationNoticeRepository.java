package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.DonationNotice;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface DonationNoticeRepository extends JpaRepository<DonationNotice, Long> {
    String VISIBLE = "n.recipient.id=:caller and n.notification.user.id=:caller "
            + "and d.recordOrigin=com.company.project.module.donation.enums.DonationRecordOrigin.MVP_RECORDED "
            + "and ((n.ownerOnly=true and o.id=:caller) "
            + "or (n.ownerOnly=false and d.donor.id=:caller))";
    String SCOPE = " join n.donation d left join d.clan c left join c.owner o ";

    @Query(value = "select n from DonationNotice n join fetch n.notification" + SCOPE + "where " + VISIBLE
            + " order by n.notification.createdAt desc, n.id desc",
            countQuery = "select count(n) from DonationNotice n" + SCOPE + "where " + VISIBLE)
    Page<DonationNotice> inbox(@Param("caller") Long caller, Pageable page);

    @Query("select count(n) from DonationNotice n" + SCOPE + "where " + VISIBLE
            + " and n.notification.status=com.company.project.module.notification.enums.NotificationStatus.SENT")
    long unread(@Param("caller") Long caller);

    @Query("select c.id from DonationNotice n" + SCOPE + "where " + VISIBLE + " and n.notification.id=:id")
    Optional<Long> visibleClan(@Param("caller") Long caller, @Param("id") Long id);

    @Query("select n from DonationNotice n join fetch n.notification" + SCOPE + "where " + VISIBLE + " and n.notification.id=:id")
    Optional<DonationNotice> visible(@Param("caller") Long caller, @Param("id") Long id);
}
