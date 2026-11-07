package com.company.project.module.clan.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransferClanOwnershipRequest {
    @NotNull(message = "New owner user ID is required")
    private Long newOwnerUserId;
}
