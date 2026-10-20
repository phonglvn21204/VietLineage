package com.company.project.module.moderation;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReportTwoNodeControlTest {
    @Test
    void onlySelectedActorCanClaimAndThePlanHasFiniteSlots() {
        var plan = new ReportTwoNodeControl.Plan("HOLD", Set.of(7L), 2);
        assertThat(plan.claim(9)).isFalse();
        assertThat(plan.claim(7)).isTrue();
        assertThat(plan.claim(7)).isTrue();
        assertThat(plan.claim(7)).isFalse();
    }

    @Test
    void unknownModeAndUnboundedScopeAreRejected() {
        assertThatThrownBy(() -> new ReportTwoNodeControl.Plan("UNKNOWN", Set.of(7L), 1)).isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> new ReportTwoNodeControl.Plan("HOLD", Set.of(7L), 17)).isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> new ReportTwoNodeControl.Plan("HOLD", Set.of(0L), 1)).isInstanceOf(AssertionError.class);
    }

    @Test
    void outstandingRequestsCannotBeOverwrittenByAnotherPlan() {
        var control = new ReportTwoNodeControl();
        var first = control.arm("HOLD", Set.of(7L), 1);
        assertThatThrownBy(() -> control.arm("OBSERVE", Set.of(7L), 1)).isInstanceOf(AssertionError.class);
        first.release.countDown();
        assertThatThrownBy(() -> control.arm("OBSERVE", Set.of(7L), 1)).isInstanceOf(AssertionError.class);
        first.finished.countDown();
        assertThat(control.arm("OBSERVE", Set.of(7L), 1)).isNotSameAs(first);
    }

    @Test
    void rollbackFaultIsSingleUseAndScopedToAnActor() {
        var control = new ReportTwoNodeControl();
        control.failAfterCharge(7);
        assertThat(control.rollback(9)).isFalse();
        assertThat(control.rollback(7)).isTrue();
        assertThat(control.rollback(7)).isFalse();
    }
}
