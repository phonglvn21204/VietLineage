package com.company.project.module.familytree.support.kinship;

import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.TemporalState;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Bounds;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge;
import com.company.project.module.familytree.model.FamilyGraphSnapshot.Node;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

@Component
public class RelationshipTemporalEvaluator {
    public TemporalState evaluate(Edge edge, LocalDate requested, Node from, Node to) {
        if (edge.isParent() && edge.kind() == ParentageKind.BIOLOGICAL) {
            return TemporalState.NOT_APPLICABLE;
        }
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        boolean current = requested == null || requested.equals(today);
        LocalDate date = requested == null ? today : requested;
        Bounds start = edge.validFrom(), end = edge.validUntil();
        if (start != null && start.earliest() != null && date.isBefore(start.earliest())) {
            return TemporalState.INACTIVE;
        }
        if (end != null && end.latest() != null && date.isAfter(end.latest())) {
            return TemporalState.INACTIVE;
        }
        boolean deathUncertain = false;
        if (edge.isPartnership()) {
            for (Node person : List.of(from, to)) {
                if (person.latestDeath() != null && date.isAfter(person.latestDeath())) {
                    return TemporalState.INACTIVE;
                }
                if (person.earliestDeath() != null && !date.isBefore(person.earliestDeath())) {
                    deathUncertain = true;
                }
            }
        }
        if (edge.isPartnership() && current) {
            if (from.lifeStatus() == LifeStatus.DECEASED
                    || to.lifeStatus() == LifeStatus.DECEASED) {
                return TemporalState.HISTORICAL;
            }
            if (edge.partnershipState() == PartnershipState.DIVORCED
                    || edge.partnershipState() == PartnershipState.ENDED
                    || edge.partnershipState() == PartnershipState.ANNULLED
                    || edge.partnershipState() == PartnershipState.WIDOWED) {
                return TemporalState.HISTORICAL;
            }
            if (edge.partnershipState() == PartnershipState.ACTIVE
                    || edge.partnershipState() == PartnershipState.SEPARATED) {
                // An explicit current-state fact is distinct from an unknown wedding date.
                if (deathUncertain
                        || start != null && start.latest() != null && date.isBefore(start.latest())
                        || end != null && end.earliest() != null && date.isAfter(end.earliest())) {
                    return TemporalState.POSSIBLY_ACTIVE;
                }
                return TemporalState.DEFINITELY_ACTIVE;
            }
        }
        boolean began = start != null && start.latest() != null && !date.isBefore(start.latest());
        boolean notEnded = end != null && end.earliest() != null && !date.isAfter(end.earliest());
        return began && notEnded && !deathUncertain
                ? TemporalState.DEFINITELY_ACTIVE
                : TemporalState.POSSIBLY_ACTIVE;
    }

    static boolean eligible(Edge edge, TemporalState state, LocalDate requested) {
        if (state != TemporalState.INACTIVE && state != TemporalState.HISTORICAL) {
            return true;
        }
        if (requested != null) {
            return false;
        }
        return edge.validFrom() == null
                || edge.validFrom().earliest() == null
                || !edge.validFrom()
                        .earliest()
                        .isAfter(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")));
    }

    static TemporalState pathState(List<Long> ids, Map<Long, TemporalState> states) {
        boolean possible = false;
        for (Long id : ids) {
            TemporalState state = states.get(id);
            if (state == TemporalState.INACTIVE || state == TemporalState.HISTORICAL) {
                return TemporalState.HISTORICAL;
            }
            possible |= state == TemporalState.POSSIBLY_ACTIVE;
        }
        return possible ? TemporalState.POSSIBLY_ACTIVE : TemporalState.DEFINITELY_ACTIVE;
    }


}
