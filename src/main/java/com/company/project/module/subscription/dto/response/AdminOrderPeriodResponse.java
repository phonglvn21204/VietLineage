package com.company.project.module.subscription.dto.response;

import java.time.Instant;

public record AdminOrderPeriodResponse(long periodId, Instant startsAt, Instant endsAt) {
}
