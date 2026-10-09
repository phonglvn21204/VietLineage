package com.company.project.module.location.repository;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.location.entity.Location;
import com.company.project.module.location.enums.AncestralLocationType;
import com.company.project.module.location.enums.LocationVisibility;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;

/** Task 12B: visibility-filtered paging is exact at SQL level. */
@DataJpaTest
@org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase(replace=org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace.NONE)
class LocationVisibilityRepositoryTest {

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private LocationRepository locations;

    private Clan saveClan(String code) {
        Clan clan = Clan.builder().name("Visibility Clan").code(code).build();
        entityManager.persistAndFlush(clan);
        return clan;
    }

    private Location saveLocation(Clan clan, String name,
            AncestralLocationType type, LocationVisibility visibility) {
        Location location = Location.builder()
                .clan(clan).name(name).locationType(type).visibility(visibility).build();
        entityManager.persistAndFlush(location);
        return location;
    }

    @Test
    void visibilityIn_pagingCountsOnlyVisibleRows() {
        Clan clan = saveClan("VIS_" + UUID.randomUUID().toString().substring(0, 8));
        saveLocation(clan, "pub-1", AncestralLocationType.HISTORICAL_SITE, LocationVisibility.PUBLIC);
        saveLocation(clan, "pub-2", AncestralLocationType.CEMETERY, LocationVisibility.PUBLIC);
        saveLocation(clan, "mem-1", AncestralLocationType.ANCESTRAL_HOUSE, LocationVisibility.MEMBERS_ONLY);
        saveLocation(clan, "mem-2", AncestralLocationType.ANCESTRAL_HOUSE, LocationVisibility.MEMBERS_ONLY);
        saveLocation(clan, "priv-1", AncestralLocationType.CLAN_TEMPLE, LocationVisibility.PRIVATE);
        saveLocation(clan, "priv-2", AncestralLocationType.CLAN_TEMPLE, LocationVisibility.PRIVATE);
        entityManager.clear();

        Set<LocationVisibility> memberView =
                EnumSet.of(LocationVisibility.PUBLIC, LocationVisibility.MEMBERS_ONLY);
        Page<Location> page = locations.findByClanIdAndVisibilityIn(
                clan.getId(), memberView, PageRequest.of(0, 1, Sort.by("id").descending()));

        assertThat(page.getTotalElements()).isEqualTo(4);
        assertThat(page.getTotalPages()).isEqualTo(4);
        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).getVisibility())
                .isNotEqualTo(LocationVisibility.PRIVATE);
    }

    @Test
    void visibilityInAndType_filtersBothDimensions() {
        Clan clan = saveClan("VTYPE_" + UUID.randomUUID().toString().substring(0, 8));
        saveLocation(clan, "house-1", AncestralLocationType.ANCESTRAL_HOUSE, LocationVisibility.PUBLIC);
        saveLocation(clan, "house-2", AncestralLocationType.ANCESTRAL_HOUSE, LocationVisibility.PRIVATE);
        saveLocation(clan, "grave-1", AncestralLocationType.CEMETERY, LocationVisibility.PRIVATE);
        entityManager.clear();

        Page<Location> page = locations.findByClanIdAndVisibilityInAndLocationType(
                clan.getId(), EnumSet.allOf(LocationVisibility.class),
                AncestralLocationType.ANCESTRAL_HOUSE, PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).allMatch(
                l -> l.getLocationType() == AncestralLocationType.ANCESTRAL_HOUSE);
    }

    @Test
    void findByIdAndClanId_scopesToOneClan() {
        Clan clanA = saveClan("VCLANA_" + UUID.randomUUID().toString().substring(0, 8));
        Clan clanB = saveClan("VCLANB_" + UUID.randomUUID().toString().substring(0, 8));
        Location inB = saveLocation(clanB, "only-b",
                AncestralLocationType.OTHER, LocationVisibility.PUBLIC);
        entityManager.clear();

        assertThat(locations.findByIdAndClanId(inB.getId(), clanB.getId())).isPresent();
        assertThat(locations.findByIdAndClanId(inB.getId(), clanA.getId())).isEmpty();
        assertThat(locations.findByIdAndClanId(999999L, clanA.getId())).isEmpty();
    }

    @Test
    void scopedDetailQuery_hidesNonPublicRowsInDatabasePredicate() {
        Clan clan = saveClan("VDET_" + UUID.randomUUID().toString().substring(0, 8));
        Location publicOne = saveLocation(clan, "visible",
                AncestralLocationType.OTHER, LocationVisibility.PUBLIC);
        Location privateOne = saveLocation(clan, "hidden",
                AncestralLocationType.CEMETERY, LocationVisibility.PRIVATE);
        entityManager.clear();

        Set<LocationVisibility> publicOnly = Set.of(LocationVisibility.PUBLIC);
        assertThat(locations.findByIdAndClanIdAndVisibilityIn(
                publicOne.getId(), clan.getId(), publicOnly)).isPresent();
        assertThat(locations.findByIdAndClanIdAndVisibilityIn(
                privateOne.getId(), clan.getId(), publicOnly)).isEmpty();
    }
}

