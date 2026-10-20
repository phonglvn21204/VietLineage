package com.company.project.module.event.repository;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.location.entity.Location;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.OptimisticLockException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class EventModelTest {
    @Autowired private EntityManager em;
    @Autowired private EntityManagerFactory factory;
    @Autowired private PlatformTransactionManager transactions;

    @Test
    void builderDefaultsToUnpublishedOtherWithZeroVersion() {
        Event event = Event.builder().name("Fixture").build();
        defaults(event);
        assertThat(event.getMediaAssets()).isEmpty();
        assertThat(event.getDonations()).isEmpty();
        assertThat(event.getNotificationRules()).isEmpty();
    }

    @Test
    void noArgsDefaultsToUnpublishedOtherWithZeroVersion() {
        defaults(new Event());
    }

    @ParameterizedTest
    @EnumSource(EventType.class)
    void typePersistsAsItsNameRatherThanOrdinal(EventType type) {
        long id = tx().execute(status -> {
            Event event = event();
            event.setType(type);
            em.persist(event);
            em.flush();
            return event.getId();
        });
        tx().executeWithoutResult(status -> {
            assertThat(em.find(Event.class, id).getType()).isEqualTo(type);
            assertThat(em.createNativeQuery("select event_type from events where id = :id")
                    .setParameter("id", id).getSingleResult()).isEqualTo(type.name());
        });
    }

    @ParameterizedTest
    @EnumSource(EventStatus.class)
    void statusAndVersionSurviveCommitAndReload(EventStatus eventStatus) {
        long id = tx().execute(status -> {
            Event event = event();
            event.setStatus(eventStatus);
            event.setStartTime(LocalDateTime.of(2026, 11, 15, 9, 0));
            em.persist(event);
            em.flush();
            return event.getId();
        });
        tx().executeWithoutResult(status -> {
            Event loaded = em.find(Event.class, id);
            assertThat(loaded.getStatus()).isEqualTo(eventStatus);
            assertThat(loaded.getVersion()).isZero();
            assertThat(loaded.getCreatedAt()).isNotNull();
            assertThat(loaded.getUpdatedAt()).isNotNull();
            assertThat(em.createNativeQuery("select status from events where id = :id")
                    .setParameter("id", id).getSingleResult()).isEqualTo(eventStatus.name());
        });
    }

    @Test
    void existingReferencesMediaAndSubsecondTimesSurviveRoundTrip() {
        long id = tx().execute(status -> {
            Event event = event();
            var tree = FamilyTree.builder().clan(event.getClan()).name("Fixture").build();
            em.persist(tree);
            var member = FamilyMember.builder().familyTree(tree).fullName("Fixture").build();
            em.persist(member);
            var user = User.builder().email(UUID.randomUUID() + "@example.invalid")
                    .passwordHash("unused-fixture").build();
            em.persist(user);
            var location = Location.builder().clan(event.getClan()).name("Fixture").build();
            em.persist(location);
            var media = MediaAsset.builder().build();
            em.persist(media);
            event.setOrganizer(user);
            event.setRelatedMember(member);
            event.setLocation(location);
            event.getMediaAssets().add(media);
            event.setStartTime(LocalDateTime.of(1900, 1, 1, 9, 0).withNano(123456000));
            event.setEndTime(event.getStartTime().plusHours(1));
            em.persist(event);
            em.flush();
            return event.getId();
        });
        tx().executeWithoutResult(status -> {
            Event loaded = em.find(Event.class, id);
            assertThat(loaded.getOrganizer()).isNotNull();
            assertThat(loaded.getLocation()).isNotNull();
            assertThat(loaded.getRelatedMember().getFamilyTree().getClan().getId())
                    .isEqualTo(loaded.getClan().getId());
            assertThat(loaded.getMediaAssets()).hasSize(1);
            assertThat(loaded.getStartTime().getNano()).isEqualTo(123456000);
            assertThat(loaded.getEndTime()).isEqualTo(loaded.getStartTime().plusHours(1));
            defaults(loaded);
        });
    }

    @Test
    void twoIndependentTransactionsRejectStaleUpdateWithoutLostData() {
        long id = tx().execute(status -> {
            Event event = event();
            em.persist(event);
            em.flush();
            return event.getId();
        });
        EntityManager first = factory.createEntityManager();
        EntityManager second = factory.createEntityManager();
        try {
            first.getTransaction().begin();
            second.getTransaction().begin();
            Event winner = first.find(Event.class, id);
            Event stale = second.find(Event.class, id);
            assertThat(stale.getVersion()).isEqualTo(winner.getVersion());
            winner.setName("Committed fixture");
            first.getTransaction().commit();
            stale.setDescription("Stale fixture");
            assertThrows(OptimisticLockException.class, second::flush);
        } finally {
            if (first.getTransaction().isActive()) {
                first.getTransaction().rollback();
            }
            if (second.getTransaction().isActive()) {
                second.getTransaction().rollback();
            }
            first.close();
            second.close();
        }
        tx().executeWithoutResult(status -> {
            Event actual = em.find(Event.class, id);
            assertThat(actual.getName()).isEqualTo("Committed fixture");
            assertThat(actual.getDescription()).isNull();
            assertThat(actual.getVersion()).isEqualTo(1);
        });
    }

    @Test
    void referenceMoveAndSanitizationEachAdvanceVersion() {
        long id = tx().execute(status -> {
            Event event = event();
            em.persist(event);
            em.flush();
            return event.getId();
        });
        tx().executeWithoutResult(status -> {
            Event event = em.find(Event.class, id);
            var tree = FamilyTree.builder().clan(event.getClan()).name("Fixture").build();
            em.persist(tree);
            var target = FamilyMember.builder().familyTree(tree).fullName("Fixture").build();
            em.persist(target);
            event.setRelatedMember(target);
            em.flush();
            assertThat(event.getVersion()).isEqualTo(1);
        });
        tx().executeWithoutResult(status -> {
            Event event = em.find(Event.class, id);
            event.setName("[redacted]");
            event.setDescription(null);
            event.getMediaAssets().clear();
            em.flush();
            assertThat(event.getVersion()).isEqualTo(2);
        });
    }

    private Event event() {
        var clan = Clan.builder().name("Fixture").code("EVT_" + UUID.randomUUID()).build();
        em.persist(clan);
        return Event.builder().clan(clan).name("Fixture").build();
    }

    private TransactionTemplate tx() {
        return new TransactionTemplate(transactions);
    }

    private void defaults(Event event) {
        assertThat(event.getType()).isEqualTo(EventType.OTHER);
        assertThat(event.getStatus()).isEqualTo(EventStatus.DRAFT);
        assertThat(event.getVersion()).isZero();
    }
}
