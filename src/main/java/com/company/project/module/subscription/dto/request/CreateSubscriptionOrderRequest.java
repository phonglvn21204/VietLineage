package com.company.project.module.subscription.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record CreateSubscriptionOrderRequest(@NotBlank @Size(max = 100) String planCode,
                                             @NotNull @PositiveOrZero Long planVersion) {
}
