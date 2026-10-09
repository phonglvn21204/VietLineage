package com.company.project.module.location.repository;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.entity.Event;
import com.company.project.module.location.entity.Location;
import com.company.project.module.location.enums.AncestralLocationType;
import com.company.project.module.location.enums.LocationVisibility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

import static org.assertj.core.api.Assertions.assertThat;

/** Task 12A: tests the existing Location entity extended without breaking Event FK. */
@DataJpaTest
@org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase(replace=org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace.NONE)
class AncestralLocationModelTest {

    @Autowired
    private TestEntityManager entityManager;

    @Test
    void builderProvidesPrivacySafeDefaults() {
        Location location = Location.builder().name("Nha tho ho").build();

        assertThat(location.getLocationType()).isEqualTo(AncestralLocationType.OTHER);
        assertThat(location.getVisibility()).isEqualTo(LocationVisibility.MEMBERS_ONLY);
    }

    @Test
    void noArgsConstructorProvidesPrivacySafeDefaults() {
        Location location = new Location();

        assertThat(location.getLocationType()).isEqualTo(AncestralLocationType.OTHER);
        assertThat(location.getVisibility()).isEqualTo(LocationVisibility.MEMBERS_ONLY);
    }

    @Test
    void persistsAndReloadsLocationWithTypeAndVisibility() {
        Clan clan = saveClan("CLAN_T12A_1");
        Location location = Location.builder()
                .clan(clan)
                .name("Nha tho to")
                .locationType(AncestralLocationType.ANCESTRAL_HOUSE)
                .visibility(LocationVisibility.PUBLIC)
                .address("Hue, Viet Nam")
                .commune("Phuong vi du")
                .district("Quan vi du")
                .province("Hue")
                .latitude(16.4637)
                .longitude(107.5909)
                .description("Di tich dong ho")
                .build();
        entityManager.persistAndFlush(location);
        Long id = location.getId();
        entityManager.clear();

        Location actual = entityManager.find(Location.class, id);
        assertThat(actual.getClan().getId()).isEqualTo(clan.getId());
        assertThat(actual.getLocationType()).isEqualTo(AncestralLocationType.ANCESTRAL_HOUSE);
        assertThat(actual.getVisibility()).isEqualTo(LocationVisibility.PUBLIC);
        assertThat(actual.getName()).isEqualTo("Nha tho to");
        assertThat(actual.getAddress()).isEqualTo("Hue, Viet Nam");
        assertThat(actual.getCommune()).isEqualTo("Phuong vi du");
        assertThat(actual.getDistrict()).isEqualTo("Quan vi du");
        assertThat(actual.getProvince()).isEqualTo("Hue");
        assertThat(actual.getLatitude()).isEqualTo(16.4637);
        assertThat(actual.getLongitude()).isEqualTo(107.5909);
        assertThat(actual.getCreatedAt()).isNotNull();
        assertThat(actual.getUpdatedAt()).isNotNull();
    }

    @Test
    void locationKeepsExistingEventAssociation() {
        Clan clan = saveClan("CLAN_T12A_2");
        Location location = Location.builder()
                .clan(clan)
                .name("Tu duong")
                .locationType(AncestralLocationType.CLAN_TEMPLE)
                .visibility(LocationVisibility.PRIVATE)
                .build();
        entityManager.persistAndFlush(location);

        Event event = Event.builder()
                .clan(clan)
                .location(location)
                .name("Gio to")
                .build();
        entityManager.persistAndFlush(event);
        Long eventId = event.getId();
        Long locationId = location.getId();
        entityManager.clear();

        Event actual = entityManager.find(Event.class, eventId);
        assertThat(actual.getLocation().getId()).isEqualTo(locationId);
        assertThat(actual.getLocation().getLocationType()).isEqualTo(AncestralLocationType.CLAN_TEMPLE);
        assertThat(actual.getLocation().getVisibility()).isEqualTo(LocationVisibility.PRIVATE);
    }

    @Test
    void defaultValuesSurviveDatabaseRoundTrip() {
        Clan clan = saveClan("CLAN_T12A_3");
        Location location = Location.builder().clan(clan).name("Dia diem cu").build();
        entityManager.persistAndFlush(location);
        Long id = location.getId();
        entityManager.clear();

        Location actual = entityManager.find(Location.class, id);
        assertThat(actual.getLocationType()).isEqualTo(AncestralLocationType.OTHER);
        assertThat(actual.getVisibility()).isEqualTo(LocationVisibility.MEMBERS_ONLY);
    }

    private Clan saveClan(String code) {
        Clan clan = Clan.builder().name("Ho kiem thu Task 12A").code(code).build();
        entityManager.persistAndFlush(clan);
        return clan;
    }
}

