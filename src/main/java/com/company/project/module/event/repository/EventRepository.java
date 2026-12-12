package com.company.project.module.event.repository;

import com.company.project.module.event.entity.Event;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Restricts location deletion while events reference the location.
 */
@Repository
public interface EventRepository extends JpaRepository<Event, Long>, EventReadRepository {
    boolean existsByLocationId(Long locationId);

    List<Event> findByRelatedMemberIdAndOccurrenceYear(Long memberId, Integer year);

    @Query("select e.id from Event e where e.occurrenceKey = :key or "
            + "(e.relatedMember.id = :memberId and e.occurrenceYear = :year and e.occurrenceLeapMonth = :leap) "
            + "order by e.id")
    List<Long> findOccurrenceIds(@Param("key") String key, @Param("memberId") Long memberId,
            @Param("year") int year, @Param("leap") boolean leap);

    @Query("select e from Event e "
            + "left join fetch e.relatedMember m "
            + "left join fetch m.familyTree t "
            + "left join fetch t.clan tc "
            + "left join fetch e.location l "
            + "left join fetch l.clan lc "
            + "where e.clan.id = :clanId "
            + "and (e.occurrenceKey in :keys or (e.relatedMember.id in :memberIds and e.occurrenceYear is not null)) "
            + "order by e.id")
    List<Event> findOccurrenceCandidates(@Param("clanId") Long clanId,
            @Param("keys") Collection<String> keys,
            @Param("memberIds") Collection<Long> memberIds);

    @Query("select e.id from Event e where e.clan.id = :clanId and e.recurrenceSeries.id = :seriesId "
            + "and e.startTime > :now order by e.id")
    List<Long> futureRecurrenceIds(@Param("clanId") Long clanId, @Param("seriesId") Long seriesId,
            @Param("now") java.time.LocalDateTime now, org.springframework.data.domain.Pageable page);

    Optional<Event> findByIdAndClanId(Long id, Long clanId);

    boolean existsByIdAndClanId(Long id, Long clanId);

    // Lock the scalar row before hydration: PostgreSQL follow-on entity locking can read a deleted row.
    @Query(value = "select id from events where id = :id and clan_id = :clanId for update", nativeQuery = true)
    Optional<Long> lockIdByIdAndClanId(@Param("id") Long id, @Param("clanId") Long clanId);

    default Optional<Event> findOneByIdAndClanId(Long id, Long clanId) {
        return lockIdByIdAndClanId(id, clanId).flatMap(lockedId -> findByIdAndClanId(lockedId, clanId));
    }

    @Query("select e.branch.tree.id from Event e where e.id=:eventId and e.clan.id=:clanId")
    Optional<Long> findBranchTreeId(@Param("clanId") Long clanId, @Param("eventId") Long eventId);

    // Native deletion leaves inbound/join rows intact: the DB, not collection cleanup, decides safety.
    @Modifying(flushAutomatically = true)
    @Query(value = "delete from events where id = :id and clan_id = :clanId "
            + "and version = :version and status = 'DRAFT'", nativeQuery = true)
    int deleteDraftRow(@Param("id") Long id, @Param("clanId") Long clanId, @Param("version") long version);

    // Scalar first touch: acquire genealogy tree locks before loading a managed Event/member.
    @Query("select m.familyTree.id from Event e left join e.relatedMember m "
            + "where e.id = :eventId and e.clan.id = :clanId")
    Optional<Long> findRelatedTreeId(@Param("clanId") Long clanId, @Param("eventId") Long eventId);

    @Query("select count(d) from Donation d where d.event.id = :eventId")
    long countDonations(@Param("eventId") Long eventId);

    @Query("select count(r) from NotificationRule r where r.event.id = :eventId")
    long countNotificationRules(@Param("eventId") Long eventId);

    @Query(value = "select count(*) from event_media where event_id = :eventId", nativeQuery = true)
    long countMedia(@Param("eventId") Long eventId);
}

