package com.company.project.module.familytree.support.kinship;

import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;

class RelationshipTimeBoundaryTest {
    private final RelationshipTemporalEvaluator evaluator = new RelationshipTemporalEvaluator();
    private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
    private final LocalDate past = LocalDate.of(2000, 1, 15);

    @ParameterizedTest
    @CsvSource({"ACTIVE,DEFINITELY_ACTIVE", "SEPARATED,DEFINITELY_ACTIVE", "DIVORCED,HISTORICAL", "ENDED,HISTORICAL", "ANNULLED,HISTORICAL", "WIDOWED,HISTORICAL"})
    void explicitCurrentPartnershipStateDoesNotRequireAnInventedWeddingDate(PartnershipState state, TemporalState expected) {
        var edge = spouse(state, null, null);
        assertThat(evaluator.evaluate(edge, null, living(1), living(2))).isEqualTo(expected);
        assertThat(evaluator.evaluate(edge, today, living(1), living(2))).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"true,false", "false,true", "true,true"})
    void deathWithoutADateMarksACurrentPartnershipHistorical(boolean first, boolean second) {
        var from = node(1, first ? LifeStatus.DECEASED : LifeStatus.ALIVE, null, null);
        var to = node(2, second ? LifeStatus.DECEASED : LifeStatus.ALIVE, null, null);
        assertThat(evaluator.evaluate(spouse(PartnershipState.ACTIVE, null, null), null, from, to)).isEqualTo(TemporalState.HISTORICAL);
    }

    @ParameterizedTest
    @ValueSource(strings = {"before-start", "after-end", "start-inclusive", "end-inclusive", "uncertain-start", "uncertain-end", "no-start-latest", "no-end-earliest"})
    void historicalQueriesRespectBoundsAndDoNotTurnPartialDatesIntoCertainty(String boundary) {
        Bounds start = bounds(past.minusDays(10), past.minusDays(1));
        Bounds end = bounds(past.plusDays(1), past.plusDays(10));
        switch (boundary) {
            case "before-start" -> start = bounds(past.plusDays(1), past.plusDays(2));
            case "after-end" -> end = bounds(past.minusDays(2), past.minusDays(1));
            case "start-inclusive" -> start = bounds(past, past);
            case "end-inclusive" -> end = bounds(past, past);
            case "uncertain-start" -> start = bounds(past.minusDays(1), past.plusDays(1));
            case "uncertain-end" -> end = bounds(past.minusDays(1), past.plusDays(1));
            case "no-start-latest" -> start = bounds(past.minusDays(1), null);
            case "no-end-earliest" -> end = bounds(null, past.plusDays(1));
            default -> throw new IllegalArgumentException(boundary);
        }
        TemporalState expected = boundary.equals("before-start") || boundary.equals("after-end") ? TemporalState.INACTIVE
                : boundary.equals("start-inclusive") || boundary.equals("end-inclusive") ? TemporalState.DEFINITELY_ACTIVE : TemporalState.POSSIBLY_ACTIVE;
        assertThat(evaluator.evaluate(spouse(PartnershipState.ENDED, start, end), past, living(1), living(2))).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"true,INACTIVE", "false,POSSIBLY_ACTIVE"})
    void recordedDeathBoundsApplyToEitherSpouseWithoutChoosingAnExactDeathDate(boolean definitelyDead, TemporalState expected) {
        var deceased = node(1, LifeStatus.UNKNOWN, past.minusDays(10), definitelyDead ? past.minusDays(1) : past.plusDays(1));
        var edge = spouse(PartnershipState.ACTIVE, bounds(past.minusDays(20), past.minusDays(20)), bounds(past.plusDays(20), past.plusDays(20)));
        assertThat(evaluator.evaluate(edge, past, deceased, living(2))).isEqualTo(expected);
        assertThat(evaluator.evaluate(edge, past, living(2), deceased)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"death-range", "start-range", "end-range"})
    void currentActiveStatusCannotEraseUncertaintyInRecordedBounds(String uncertainty) {
        Bounds start = uncertainty.equals("start-range") ? bounds(today.minusDays(1), today.plusDays(1)) : null;
        Bounds end = uncertainty.equals("end-range") ? bounds(today.minusDays(1), today.plusDays(1)) : null;
        Node from = uncertainty.equals("death-range") ? node(1, LifeStatus.UNKNOWN, today, today.plusDays(1)) : living(1);
        assertThat(evaluator.evaluate(spouse(PartnershipState.ACTIVE, start, end), null, from, living(2))).isEqualTo(TemporalState.POSSIBLY_ACTIVE);
    }

    @ParameterizedTest
    @CsvSource({"BIOLOGICAL,NOT_APPLICABLE", "ADOPTIVE,DEFINITELY_ACTIVE"})
    void biologicalParentageHasNoPartnershipLifetimeWhileAdoptionUsesItsRecordedPeriod(ParentageKind kind, TemporalState expected) {
        var edge = new Edge(1L, 0, 1L, 2L, RelationshipType.PARENT_CHILD, kind, ParentRole.FATHER, null, null, null,
                bounds(past.minusDays(1), past.minusDays(1)), bounds(past.plusDays(1), past.plusDays(1)));
        assertThat(evaluator.evaluate(edge, past, living(1), living(2))).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"INACTIVE,true,false", "HISTORICAL,true,false", "POSSIBLY_ACTIVE,true,true", "DEFINITELY_ACTIVE,true,true", "NOT_APPLICABLE,true,true",
            "HISTORICAL,false,true", "INACTIVE,false,true"})
    void explicitHistoricalQueriesExcludeInactiveEdgesWhileUndatedNavigationCanExplainHistory(TemporalState state,
            boolean requested, boolean expected) {
        assertThat(RelationshipTemporalEvaluator.eligible(spouse(PartnershipState.ENDED, null, null), state,
                requested ? past : null)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"future", "unknown-earliest", "past", "today"})
    void undatedNavigationStillExcludesRelationshipsKnownToStartInTheFuture(String start) {
        Bounds bounds = bounds(start.equals("unknown-earliest") ? null : start.equals("future") ? today.plusDays(1)
                : start.equals("past") ? today.minusDays(1) : today, today.plusDays(2));
        assertThat(RelationshipTemporalEvaluator.eligible(spouse(PartnershipState.ENDED, bounds, null), TemporalState.HISTORICAL, null))
                .isEqualTo(!start.equals("future"));
    }

    @ParameterizedTest
    @CsvSource({"DEFINITELY_ACTIVE,NOT_APPLICABLE,DEFINITELY_ACTIVE", "DEFINITELY_ACTIVE,POSSIBLY_ACTIVE,POSSIBLY_ACTIVE",
            "POSSIBLY_ACTIVE,HISTORICAL,HISTORICAL", "INACTIVE,POSSIBLY_ACTIVE,HISTORICAL", "POSSIBLY_ACTIVE,INACTIVE,HISTORICAL"})
    void aPathRetainsItsLeastCertainOrHistoricalEdge(TemporalState first, TemporalState second, TemporalState expected) {
        assertThat(RelationshipTemporalEvaluator.pathState(List.of(1L, 2L), Map.of(1L, first, 2L, second))).isEqualTo(expected);
    }

    private Bounds bounds(LocalDate earliest, LocalDate latest) {
        DateQualifier qualifier = earliest == null ? DateQualifier.BEFORE : latest == null ? DateQualifier.AFTER
                : earliest.equals(latest) ? DateQualifier.EXACT : DateQualifier.RANGE;
        return new Bounds(GenealogyCalendar.SOLAR, DatePrecision.DAY, qualifier, earliest, latest);
    }

    private Edge spouse(PartnershipState state, Bounds start, Bounds end) {
        return new Edge(1L, 0, 1L, 2L, RelationshipType.SPOUSE, null, null, state, "synthetic", null, start, end);
    }

    private Node living(long id) {
        return node(id, LifeStatus.ALIVE, null, null);
    }

    private Node node(long id, LifeStatus life, LocalDate earliestDeath, LocalDate latestDeath) {
        return new Node(id, "Synthetic " + id, Gender.UNKNOWN, life, null, null, null, earliestDeath, latestDeath, false, null);
    }
}
