package com.company.project.module.donation.model;

import com.company.project.module.donation.enums.RefundRequestStatus;
import com.company.project.module.donation.exception.DonationException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RefundReservationDecisionTest {
    @Test
    void refundStateMachineTracksPartialTransferAndReleaseWithoutOverpaying() {
        RefundReservation requested = reservation(RefundRequestStatus.REQUESTED, 100, 0, 0, 0);
        RefundReservation approved = requested.approve(amount(80));
        assertThat(approved.status()).isEqualTo(RefundRequestStatus.APPROVED);
        assertThat(approved.outstanding()).isEqualByComparingTo("80");
        RefundReservation partial = approved.transfer(amount(30));
        assertThat(partial.status()).isEqualTo(RefundRequestStatus.PARTIALLY_COMPLETED);
        assertThat(partial.outstanding()).isEqualByComparingTo("50");
        assertThat(partial.transfer(amount(50)).status()).isEqualTo(RefundRequestStatus.COMPLETED);
        RefundReservation released = partial.release();
        assertThat(released.status()).isEqualTo(RefundRequestStatus.PARTIALLY_RELEASED);
        assertThat(released.outstanding()).isZero();
        assertThat(approved.release().status()).isEqualTo(RefundRequestStatus.RELEASED);
        assertThat(requested.rejectOrWithdraw(RefundRequestStatus.REJECTED).status())
                .isEqualTo(RefundRequestStatus.REJECTED);
        assertThat(requested.rejectOrWithdraw(RefundRequestStatus.WITHDRAWN).status())
                .isEqualTo(RefundRequestStatus.WITHDRAWN);
    }

    @Test
    void invalidRecordedBalancesAndStatusesCannotBeConstructed() {
        Object[][] invalid = {
                {RefundRequestStatus.REQUESTED, 100, 1, 0, 0},
                {RefundRequestStatus.REJECTED, 100, 1, 0, 0},
                {RefundRequestStatus.WITHDRAWN, 100, 1, 0, 0},
                {RefundRequestStatus.APPROVED, 100, 0, 0, 0},
                {RefundRequestStatus.APPROVED, 100, 80, 1, 0},
                {RefundRequestStatus.APPROVED, 100, 80, 0, 1},
                {RefundRequestStatus.PARTIALLY_COMPLETED, 100, 80, 0, 0},
                {RefundRequestStatus.PARTIALLY_COMPLETED, 100, 80, 80, 0},
                {RefundRequestStatus.PARTIALLY_COMPLETED, 100, 80, 30, 1},
                {RefundRequestStatus.COMPLETED, 100, 0, 0, 0},
                {RefundRequestStatus.COMPLETED, 100, 80, 30, 0},
                {RefundRequestStatus.COMPLETED, 100, 80, 80, 1},
                {RefundRequestStatus.RELEASED, 100, 0, 0, 0},
                {RefundRequestStatus.RELEASED, 100, 80, 0, 30},
                {RefundRequestStatus.RELEASED, 100, 80, 1, 79},
                {RefundRequestStatus.PARTIALLY_RELEASED, 100, 80, 0, 80},
                {RefundRequestStatus.PARTIALLY_RELEASED, 100, 80, 30, 0},
                {RefundRequestStatus.PARTIALLY_RELEASED, 100, 80, 30, 30},
                {RefundRequestStatus.APPROVED, 100, 101, 0, 0},
                {RefundRequestStatus.APPROVED, 100, 80, 50, 40},
                {null, 100, 0, 0, 0}
        };
        for (Object[] row : invalid) {
            assertThatThrownBy(() -> reservation((RefundRequestStatus) row[0], (int) row[1],
                    (int) row[2], (int) row[3], (int) row[4]))
                    .as("status=%s balances=%s/%s/%s", row[0], row[2], row[3], row[4])
                    .isInstanceOf(DonationException.class);
        }
    }

    @Test
    void transitionsRejectWrongSourceStateTargetAndExcessPayment() {
        RefundReservation requested = reservation(RefundRequestStatus.REQUESTED, 100, 0, 0, 0);
        RefundReservation approved = requested.approve(amount(80));
        RefundReservation complete = approved.transfer(amount(80));
        assertThatThrownBy(() -> requested.transfer(amount(1))).isInstanceOf(DonationException.class);
        assertThatThrownBy(() -> complete.transfer(amount(1))).isInstanceOf(DonationException.class);
        assertThatThrownBy(() -> approved.transfer(amount(81))).isInstanceOf(DonationException.class);
        assertThatThrownBy(complete::release).isInstanceOf(DonationException.class);
        assertThatThrownBy(requested::release).isInstanceOf(DonationException.class);
        assertThatThrownBy(() -> approved.approve(amount(1))).isInstanceOf(DonationException.class);
        assertThatThrownBy(() -> approved.rejectOrWithdraw(RefundRequestStatus.REJECTED))
                .isInstanceOf(DonationException.class);
        assertThatThrownBy(() -> requested.rejectOrWithdraw(RefundRequestStatus.APPROVED))
                .isInstanceOf(DonationException.class);
    }

    private RefundReservation reservation(RefundRequestStatus status, int requested, int approved,
            int completed, int released) {
        return new RefundReservation(amount(requested), amount(approved), amount(completed), amount(released), status);
    }

    private BigDecimal amount(int value) {
        return BigDecimal.valueOf(value);
    }
}
