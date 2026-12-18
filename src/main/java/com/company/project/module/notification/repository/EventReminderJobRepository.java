package com.company.project.module.notification.repository;

import com.company.project.module.notification.entity.EventReminderJob;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface EventReminderJobRepository extends JpaRepository<EventReminderJob, Long> {
    @Query(value = "select id from event_reminder_jobs where id=:id for update", nativeQuery = true)
    Optional<Long> lockId(@Param("id") Long id);

    default Optional<EventReminderJob> locked(Long id) {
        return lockId(id).flatMap(this::findById);
    }

    List<EventReminderJob> findByRuleIdOrderById(Long ruleId);

    @Query(value = "select id from event_reminder_jobs where rule_id=:ruleId order by id for update", nativeQuery = true)
    List<Long> lockRuleJobIds(@Param("ruleId") Long ruleId);

    @Query("select j.rule.id from EventReminderJob j where j.id=:id")
    Optional<Long> ruleId(@Param("id") Long id);

    @Query(value = "select id from event_reminder_jobs where "
            + "(status='PENDING' and available_at<=:now) or (status='CLAIMED' and lease_until<=:now) "
            + "order by available_at,id limit :size for update", nativeQuery = true)
    List<Long> claimIds(@Param("now") Instant now, @Param("size") int size);

    @Query(value = "select u.id from users u where u.status='ACTIVE' and "
            + "(u.id=(select owner_id from clans where id=:clanId) or exists "
            + "(select 1 from clan_memberships m where m.user_id=u.id and m.clan_id=:clanId and m.status='ACTIVE')) "
            + "order by u.id", nativeQuery = true)
    List<Long> recipients(@Param("clanId") Long clanId);

    @Query("select distinct l.confirmedUser.id from MemberAccountLink l where l.familyTree.id=:treeId "
            + "and l.status=CONFIRMED and l.confirmedMember=l.member and l.confirmedUser.status=ACTIVE "
            + "and exists (select m.id from ClanMembership m where m.user=l.confirmedUser and m.clan.id=:clanId and m.status=ACTIVE)")
    List<Long> branchCandidates(@Param("treeId") Long treeId, @Param("clanId") Long clanId);

    // Shared SQL ACL for inbox content/count/read. Never filter an already paged result.
    String INBOX_FROM = " from event_reminder_jobs j join notification_rules r on r.id=j.rule_id "
            + "join events e on e.id=r.event_id join clans c on c.id=e.clan_id "
            + "join notifications n on n.id=j.notification_id join users u on u.id=j.recipient_id "
            + "left join family_members m on m.id=e.related_member_id "
            + "left join family_trees t on t.id=m.family_tree_id left join locations l on l.id=e.location_id "
            + "where j.recipient_id=:userId and n.user_id=:userId and u.status='ACTIVE' and j.status='SENT' "
            + "and e.status='PUBLISHED' and c.owner_id is not null "
            + "and (e.branch_id is null or e.branch_id in (:branchIds)) "
            + "and (c.owner_id=:userId or exists (select 1 from clan_memberships cm "
            + "where cm.user_id=:userId and cm.clan_id=c.id and cm.status='ACTIVE')) "
            + "and (m.id is null or (t.clan_id=c.id and m.erasure_pending=false and m.direct_identifiers_removed=false "
            + "and (c.owner_id=:userId or (m.visibility='MEMBERS_ONLY' "
            + "and (m.archived=false or m.imported_to_tree_id is not null) and m.merged_into_id is null)))) "
            + "and (l.id is null or (l.clan_id=c.id and (c.owner_id=:userId or l.visibility in ('PUBLIC','MEMBERS_ONLY')))) ";

    interface InboxRow {
        Long getId();
        Long getEventId();
        String getStatus();
        String getTitle();
        LocalDateTime getCreatedAt();
    }

    @Query(value = "select n.id as id,e.id as eventId,n.status as status,n.title as title,n.created_at as createdAt "
            + INBOX_FROM + "order by n.created_at desc,n.id desc",
            countQuery = "select count(*) " + INBOX_FROM, nativeQuery = true)
    Page<InboxRow> inbox(@Param("userId") Long userId, @Param("branchIds") List<Long> branchIds, Pageable pageable);

    default Page<InboxRow> inbox(Long userId, Pageable pageable) {
        return inbox(userId, List.of(0L), pageable);
    }

    @Query(value = "select j.id " + INBOX_FROM + "and n.id=:notificationId", nativeQuery = true)
    Optional<Long> visibleJobId(@Param("userId") Long userId, @Param("notificationId") Long notificationId,
            @Param("branchIds") List<Long> branchIds);

    default Optional<Long> visibleJobId(Long userId, Long notificationId) {
        return visibleJobId(userId, notificationId, List.of(0L));
    }
}
