package com.company.project.module.subscription.dto.response;

import java.time.Instant;

public record ClanSubscriptionResponse(Long clanId, String planCode, Instant startsAt, Instant endsAt,
                                       int maxTrees, int maxMembers, Long lastPeriodId,
                                       Instant paidThrough, Instant cancellationRequestedAt) {
}
