package com.company.project.module.subscription.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record CancelSubscriptionOrderRequest(@NotNull @PositiveOrZero Long version) {
}
