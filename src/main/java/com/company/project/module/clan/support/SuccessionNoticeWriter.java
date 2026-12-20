package com.company.project.module.clan.support;

import com.company.project.module.clan.entity.SuccessionNotice;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.SuccessionNoticeRepository;
import com.company.project.module.notification.entity.Notification;
import com.company.project.module.notification.entity.NotificationDelivery;
import com.company.project.module.notification.enums.NotificationChannel;
import com.company.project.module.notification.enums.NotificationStatus;
import com.company.project.module.notification.repository.NotificationDeliveryRepository;
import com.company.project.module.notification.repository.NotificationRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class SuccessionNoticeWriter {
    private final SuccessionNoticeRepository notices;
    private final NotificationRepository notifications;
    private final NotificationDeliveryRepository deliveries;
    private final EntityManager em;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public void write(Long clanId, String type, Long referenceId, long version, String action, Set<Long> recipients,
            boolean allMembers) {
        Set<Long> ids = new LinkedHashSet<>(recipients);
        if (allMembers) {
            ids.addAll(em.createQuery("select m.user.id from ClanMembership m where m.clan.id=:clan "
                            + "and m.status=:membership and m.user.status=:active order by m.user.id", Long.class)
                    .setParameter("clan", clanId).setParameter("membership", MembershipStatus.ACTIVE)
                    .setParameter("active", UserStatus.ACTIVE).getResultList());
        }
        for (Long id : ids) {
            User user = em.find(User.class, id);
            if (user == null || user.getStatus() != UserStatus.ACTIVE) {
                continue;
            }
            Notification notification = notifications.save(Notification.builder().user(user).type("SUCCESSION_UPDATE")
                    .title(action.startsWith("INACTIVITY_") ? inactivityTitle(action) : "PLAN".equals(type)
                            ? ("RESPONSE".equals(action) ? "Người được chỉ định đã phản hồi" : "Cập nhật chỉ định người kế nhiệm")
                            : "Cập nhật chuyển giao quyền")
                    .content("Bạn có cập nhật về kế nhiệm. Xem chi tiết trong hộp thư cá nhân.")
                    .status(NotificationStatus.SENT).build());
            deliveries.save(NotificationDelivery.builder().notification(notification).channel(NotificationChannel.IN_APP)
                    .status(NotificationStatus.SENT).sentAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)).build());
            SuccessionNotice notice = new SuccessionNotice();
            notice.setClanId(clanId);
            notice.setRecipientUserId(id);
            notice.setReferenceType(type);
            notice.setReferenceId(referenceId);
            notice.setNotificationId(notification.getId());
            notice.setSourceKey(type + ":" + referenceId + ":" + version + ":" + action + ":" + id);
            notices.save(notice);
        }
    }

    private String inactivityTitle(String action) {
        return switch (action) {
            case "INACTIVITY_WARNING" -> "Sắp chuyển quyền do chủ dòng họ không hoạt động";
            case "INACTIVITY_RETURNED" -> "Chủ dòng họ đã hoạt động trở lại";
            case "INACTIVITY_COMPLETED" -> "Đã tự động chuyển quyền chủ dòng họ";
            case "INACTIVITY_CONFIGURE" -> "Cần xác nhận kế nhiệm tự động khi chủ họ không hoạt động";
            case "INACTIVITY_ACCEPTED" -> "Người kế nhiệm đã đồng ý nhận quyền tự động";
            case "INACTIVITY_DECLINED", "INACTIVITY_DISABLED" -> "Đã tắt chuyển quyền tự động";
            default -> "Chuyển quyền tự động đã dừng, cần kiểm tra cấu hình";
        };
    }
}
