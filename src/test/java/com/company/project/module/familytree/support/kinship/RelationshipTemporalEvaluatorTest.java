package com.company.project.module.familytree.support.kinship;


import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.enums.TemporalState;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Bounds;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Node;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

class RelationshipTemporalEvaluatorTest {
    private final RelationshipTemporalEvaluator evaluator = new RelationshipTemporalEvaluator();

    @Test
    void exactIntervalHasInclusiveDateBoundsAndNoCreatedAtAssumption() {
        var edge = spouse(PartnershipState.UNKNOWN, "2000-01-01", "2000-12-31");
        assertThat(state(edge, "2000-06-01")).isEqualTo(TemporalState.DEFINITELY_ACTIVE);
        assertThat(state(edge, "2000-12-31")).isEqualTo(TemporalState.DEFINITELY_ACTIVE);
        assertThat(state(edge, "1999-12-31")).isEqualTo(TemporalState.INACTIVE);
        assertThat(state(edge, "2001-01-01")).isEqualTo(TemporalState.INACTIVE);
    }

    @Test
    void missingEndDoesNotBecomeInfinityInPastOrFuture() {
        assertThat(state(spouse(PartnershipState.ACTIVE, "1990-01-01", null), "2000-01-01"))
                .isEqualTo(TemporalState.POSSIBLY_ACTIVE);
        assertThat(state(spouse(PartnershipState.UNKNOWN, null, null), "2000-01-01"))
                .isEqualTo(TemporalState.POSSIBLY_ACTIVE);
    }

    @Test
    void explicitCurrentActiveFactCanExistWithoutWeddingDate() {
        assertThat(
                        evaluator.evaluate(
                                spouse(PartnershipState.ACTIVE, null, null),
                                null,
                                node(1, LifeStatus.ALIVE, null),
                                node(2, LifeStatus.ALIVE, null)))
                .isEqualTo(TemporalState.DEFINITELY_ACTIVE);
    }

    @Test
    void separationIsNotDivorceOrDeath() {
        assertThat(
                        evaluator.evaluate(
                                spouse(PartnershipState.SEPARATED, null, null),
                                null,
                                node(1, LifeStatus.MISSING, null),
                                node(2, LifeStatus.ALIVE, null)))
                .isEqualTo(TemporalState.DEFINITELY_ACTIVE);
    }

    @Test
    void currentDivorceOrDeceasedIsHistoricalWithoutInventingEndDate() {
        assertThat(
                        evaluator.evaluate(
                                spouse(PartnershipState.DIVORCED, null, null),
                                null,
                                node(1, LifeStatus.ALIVE, null),
                                node(2, LifeStatus.ALIVE, null)))
                .isEqualTo(TemporalState.HISTORICAL);
        assertThat(
                        evaluator.evaluate(
                                spouse(PartnershipState.ACTIVE, null, null),
                                null,
                                node(1, LifeStatus.DECEASED, null),
                                node(2, LifeStatus.ALIVE, null)))
                .isEqualTo(TemporalState.HISTORICAL);
    }

    @Test
    void pastUnknownDeathDateDoesNotPretendDeathAlreadyOccurred() {
        assertThat(
                        evaluator.evaluate(
                                spouse(PartnershipState.WIDOWED, "1980-01-01", null),
                                LocalDate.of(1990, 1, 1),
                                node(1, LifeStatus.DECEASED, null),
                                node(2, LifeStatus.ALIVE, null)))
                .isEqualTo(TemporalState.POSSIBLY_ACTIVE);
    }

    @Test
    void knownDeathDatePreventsActiveMarriageAfterDeath() {
        assertThat(
                        evaluator.evaluate(
                                spouse(PartnershipState.ACTIVE, "1980-01-01", "2020-01-01"),
                                LocalDate.of(2000, 1, 1),
                                node(1, LifeStatus.DECEASED, "1990-01-01"),
                                node(2, LifeStatus.ALIVE, null)))
                .isEqualTo(TemporalState.INACTIVE);
    }

    @Test
    void approximateAndLunarStartHaveNoInventedSolarBounds() {
        var date =
                GenealogyDate.builder()
                        .calendar(GenealogyCalendar.LUNAR)
                        .precision(DatePrecision.DAY)
                        .qualifier(DateQualifier.EXACT)
                        .year(1900)
                        .month(7)
                        .day(15)
                        .build();
        var edge =
                new Edge(
                        1L,
                        0,
                        1L,
                        2L,
                        RelationshipType.SPOUSE,
                        null,
                        null,
                        PartnershipState.UNKNOWN,
                        "episode",
                        null,
                        Bounds.from(date),
                        bound("2020-01-01"));
        assertThat(state(edge, "2000-01-01")).isEqualTo(TemporalState.POSSIBLY_ACTIVE);
    }

    @Test
    void biologicalGenealogySurvivesDeathAndRelationshipDates() {
        var edge =
                new Edge(
                        1L,
                        0,
                        1L,
                        2L,
                        RelationshipType.PARENT_CHILD,
                        ParentageKind.BIOLOGICAL,
                        ParentRole.FATHER,
                        null,
                        null,
                        null,
                        bound("2050-01-01"),
                        null);
        assertThat(
                        evaluator.evaluate(
                                edge,
                                LocalDate.of(1900, 1, 1),
                                node(1, LifeStatus.DECEASED, null),
                                node(2, LifeStatus.DECEASED, null)))
                .isEqualTo(TemporalState.NOT_APPLICABLE);
    }

    private TemporalState state(Edge edge, String asOf) {
        return evaluator.evaluate(
                edge,
                LocalDate.parse(asOf),
                node(1, LifeStatus.ALIVE, null),
                node(2, LifeStatus.ALIVE, null));
    }

    private Edge spouse(PartnershipState state, String start, String end) {
        return new Edge(
                1L,
                0,
                1L,
                2L,
                RelationshipType.SPOUSE,
                null,
                null,
                state,
                "episode",
                null,
                bound(start),
                bound(end));
    }

    private Bounds bound(String date) {
        return date == null ? null : Bounds.from(GenealogyDate.exact(LocalDate.parse(date)));
    }

    private Node node(long id, LifeStatus life, String death) {
        LocalDate d = death == null ? null : LocalDate.parse(death);
        return new Node(id, "Test", Gender.UNKNOWN, life, null, null, null, d, d, false, null);
    }
}
